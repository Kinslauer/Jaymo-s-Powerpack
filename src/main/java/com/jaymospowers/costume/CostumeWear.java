package com.jaymospowers.costume;

import com.jaymospowers.gear.WeaponKind;
import com.jaymospowers.core.ArmourWear;
import com.jaymospowers.core.gifted.GiftedCostume;
import com.jaymospowers.core.wet.Charred;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Costumes tear (Andy, 2026-11-29: "in the same way armor gets dirty/rusts costumes being made primarily of fabric should
 * rip with damage in progressing stages, and they can break leaving nothing to repair, unlike armor. the dissappear on
 * break does not cover the rig").
 * <ul>
 * <li>A worn costume's wear is its design's {@link CostumeDesign#integrity} (1 whole, 0 gone), so it goes wherever the
 * design does: off onto the item, onto a stand or a corpse, on a gifted villager.</li>
 * <li>Every blow taken in it tears it, as armour wears ({@link #CLOTH} points of a cut make rags of it): a cut most, a
 * thrust less ({@link #THRUST}), a blunt blow least ({@link #BLUNT}); fire ({@link #FIRE}) and explosions
 * ({@link #BLAST}) too. A metal plate over the part the blow lands on ({@link com.jaymospowers.gear.ArmourCover#struck}) takes {@link #PLATE_TAKES}
 * of it before the cloth does.</li>
 * <li>It shows in four stages ({@link #stage}: whole, frayed, torn, shredded), drawn as fixed rips (client
 * {@code CostumeTears}).</li>
 * <li>At 0 it's gone: off the wearer, out of the world, nothing to repair. Its metal plates fall as the ingots they took
 * (Andy: "they can drop").</li>
 * <li>Mended before then ({@link #mend}): at a Costume Table yourself, for string and wool by how torn it is, or by a
 * tailor through talk (Jaymo's Kingdoms' {@code TailorCostumes}, for a fee). Never mid-fight, as armour
 * ({@link ArmourWear#inCombat}).</li>
 * <li>A costume a symbiote has made its suit ({@link CostumeDesign#organic}: the black and white ones only; one put on
 * after it bonded at once, one worn when it bonded over a minute, Costume.ADOPTING) is no cloth: it never tears, and the rips it had close up, a stage at a time, while the suit is on
 * ({@link #KNIT_EVERY}). Only on such a host ({@link #living}): taken off and worn by anyone else it is cloth again.</li>
 * </ul>
 * Not the Rig: its pieces are armour items, worn and mended by {@link ArmourWear}.
 */
public final class CostumeWear {
	/** The damage, in cuts, that makes rags of a whole costume. */
	public static final float CLOTH = 60.0F;
	/** How much a thrust, a blunt blow, a blow with no weapon, fire and an explosion tear, against a cut's 1. */
	public static final float THRUST = 0.7F, BLUNT = 0.4F, BARE = 0.6F, FIRE = 0.5F, BLAST = 1.5F;
	/** The share of a blow a metal plate over the part it lands on takes off the cloth. */
	public static final float PLATE_TAKES = 0.5F;
	/** Where each stage begins (integrity at or under it): frayed, torn, shredded. */
	public static final float FRAYED = 0.75F, TORN = 0.5F, SHREDDED = 0.25F;
	/** A symbiote's suit knits its rips closed this much every {@link #KNIT_EVERY} ticks while it is on. */
	public static final float KNIT = 0.05F;
	public static final int KNIT_EVERY = 100;
	/** String and wool a Costume Table's mending takes, each, per stage of tearing or burning (a frayed costume one of each). */
	public static final int MEND_STRING = 1, MEND_WOOL = 1;

	private CostumeWear() {
	}

	static void init() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (!blocked && baseDamage > 0.0F) {
				tear(entity, source, baseDamage);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % KNIT_EVERY == 0) {
				for (ServerPlayer player : server.getPlayerList().getPlayers()) {
					knit(player);
				}
			}
			if (server.getTickCount() % Costume.ADOPT_CHECK_TICKS == 0) {
				for (ServerPlayer player : server.getPlayerList().getPlayers()) {
					Costume.adoptTick(player);
				}
			}
		});
	}

	/** How torn a costume at {@code integrity} looks: 0 whole, 1 frayed, 2 torn, 3 shredded. */
	public static int stage(float integrity) {
		return integrity > FRAYED ? 0 : integrity > TORN ? 1 : integrity > SHREDDED ? 2 : 3;
	}

	/** A blow taken: the costume on {@code entity} (a player's, or a gifted villager's while they have it on) tears. */
	static void tear(LivingEntity entity, DamageSource source, float damage) {
		if (!(entity.level() instanceof ServerLevel level)) {
			return;
		}
		CostumeDesign worn = entity instanceof ServerPlayer player ? Costume.shown(player) : GiftedCostume.shown(entity);
		if (worn == null || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || entity instanceof ServerPlayer host && living(host, worn)) {
			return;
		}
		if (entity instanceof ServerPlayer player && player.hasInfiniteMaterials()) {
			return;
		}
		float share = share(entity, source, worn);
		if (share <= 0.0F) {
			return;
		}
		int before = worn.tear();
		CostumeDesign torn = worn.withIntegrity(worn.integrity() - damage * share / CLOTH);
		if (torn.integrity() <= 0.0F) {
			destroy(level, entity, worn);
			return;
		}
		put(entity, torn);
		if (torn.tear() > before) {
			// a new rip: heard, and seen as scraps of it
			level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), SoundEvents.WOOL_BREAK, SoundSource.PLAYERS, 0.9F, 0.8F);
			level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, Items.STRING), entity.getX(), entity.getY() + 1.0,
				entity.getZ(), 6, 0.3, 0.5, 0.3, 0.05);
			if (entity instanceof ServerPlayer player) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.costume.tear." + torn.tear()));
			}
		}
	}

	/** How much of a blow's damage, against a cut's 1, tears the cloth: what kind of blow it is, less a plate's share. */
	private static float share(LivingEntity entity, DamageSource source, CostumeDesign worn) {
		float share;
		if (source.is(DamageTypeTags.IS_EXPLOSION)) {
			share = BLAST;
		} else if (source.is(DamageTypeTags.IS_FIRE)) {
			share = FIRE;
		} else if (source.getDirectEntity() instanceof net.minecraft.world.entity.projectile.Projectile) {
			share = THRUST;
		} else if (source.getEntity() instanceof LivingEntity) {
			ItemStack weapon = source.getWeaponItem();
			WeaponKind kind = weapon == null || weapon.isEmpty() ? null : WeaponKind.of(weapon);
			share = kind == null ? BARE : kind.blows().length == 0 ? BARE : switch (kind.blows()[0]) {
				case CUT -> 1.0F;
				case THRUST -> THRUST;
				case BLUNT -> BLUNT;
			};
		} else {
			// a fall, drowning, starving, magic: the cloth doesn't care
			return 0.0F;
		}
		if (source.getEntity() instanceof LivingEntity) {
			CostumePlates.Slot plated = plateSlot(com.jaymospowers.gear.ArmourCover.struck(entity, source));
			if (plated != null && worn.kit().plates().at(plated) != CostumePlates.Metal.NONE) {
				share *= 1.0F - PLATE_TAKES;
			}
		}
		return share;
	}

	private static CostumePlates.@Nullable Slot plateSlot(EquipmentSlot slot) {
		for (CostumePlates.Slot s : CostumePlates.Slot.values()) {
			if (s.equipment == slot) {
				return s;
			}
		}
		return null;
	}

	/** Puts the worn costume back changed: on the player, or on the gifted villager. */
	private static void put(LivingEntity entity, CostumeDesign design) {
		if (entity instanceof ServerPlayer player) {
			player.setAttached(Costume.WORN, design);
		} else {
			entity.setAttached(GiftedCostume.DESIGN, design);
		}
	}

	/**
	 * (Andy, 2026-11-29: "Red should rip the costume apart with the tendrils if you are wearing one, commenting on it being
	 * inferior") The red symbiote's tendrils tear the costume {@code player} wears off them and to pieces, as if it had worn
	 * out: gone, its plates falling. True if there was one. The symbiote's words are its own (WebSymbiote).
	 */
	public static boolean shred(ServerPlayer player) {
		CostumeDesign worn = Costume.worn(player);
		if (worn == null) {
			return false;
		}
		destroy(player.level(), player, worn, false);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SLIME_SQUISH, SoundSource.PLAYERS, 0.9F, 0.6F);
		return true;
	}

	/** It's rags: off them and gone, its plates falling as their metal. */
	private static void destroy(ServerLevel level, LivingEntity entity, CostumeDesign worn) {
		destroy(level, entity, worn, true);
	}

	private static void destroy(ServerLevel level, LivingEntity entity, CostumeDesign worn, boolean tell) {
		if (entity instanceof ServerPlayer player) {
			player.removeAttached(Costume.WORN);
			player.removeAttached(Costume.UNMASKED);
			SecretIdentity.update(player);
			if (tell) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.costume.destroyed", worn.name().isEmpty()
					? Component.translatable("item.jaymospowers.costume") : Component.literal(worn.name())));
			}
		} else {
			GiftedCostume.strip(entity);
		}
		level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), SoundEvents.WOOL_BREAK, SoundSource.PLAYERS, 1.2F, 0.6F);
		level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, Items.STRING), entity.getX(), entity.getY() + 1.0,
			entity.getZ(), 24, 0.35, 0.7, 0.35, 0.08);
		for (CostumePlates.Slot slot : CostumePlates.Slot.values()) {
			Item ingot = worn.kit().plates().at(slot).ingot();
			if (ingot != null) {
				ItemEntity drop = new ItemEntity(level, entity.getX(), entity.getY() + 1.0, entity.getZ(), new ItemStack(ingot, CostumePlates.INGOTS_PER_PLATE));
				drop.setDefaultPickUpDelay();
				level.addFreshEntity(drop);
			}
		}
	}

	/**
	 * Whether {@code worn} is living goo on {@code player} just now: a symbiote's own suit, on a host whose symbiote takes
	 * its shape (taken off and handed to someone else, it's only cloth in its shape, and tears and is mended like any).
	 */
	static boolean living(ServerPlayer player, CostumeDesign worn) {
		// (one it is still becoming is part of it too: Costume.ADOPTING)
		return (worn.organic() || player.getAttached(Costume.ADOPTING) != null) && Costume.symbioteShape(player);
	}

	/** A symbiote's suit knits its rips closed while it is on. */
	private static void knit(ServerPlayer player) {
		CostumeDesign worn = Costume.worn(player);
		if (worn != null && living(player, worn) && (worn.integrity() < 1.0F || worn.burnt() > 0) && Costume.shown(player) != null) {
			player.setAttached(Costume.WORN, worn.withIntegrity(worn.integrity() + KNIT).withBurnt(worn.burnt() - Math.round(KNIT * Charred.MAX)));
		}
	}

	/**
	 * How many stages of tearing or burning ({@link Charred}), whichever is worse, the costume {@code player} wears has to mend (0 for a whole one or none, or a symbiote's
	 * suit). For Jaymo's Kingdoms' tailors, by reflection.
	 */
	public static int tears(ServerPlayer player) {
		CostumeDesign worn = Costume.worn(player);
		return worn == null || living(player, worn) ? 0 : damage(worn);
	}

	/** {@link #tears}, of a costume of cloth (either side). */
	public static int damage(CostumeDesign worn) {
		return Math.max(worn.integrity() >= 1.0F ? 0 : worn.tear() + 1, Charred.stage(worn.burnt()));
	}

	/** Whether {@code player} can't have it mended now because they're fighting (and tells them so). */
	public static boolean fighting(ServerPlayer player) {
		if (player.hasInfiniteMaterials() || !ArmourWear.inCombat(player)) {
			return false;
		}
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.costume.mend_fighting"));
		return true;
	}

	/**
	 * Mends the costume {@code player} wears, whole again (a tailor's, by reflection, after they've been paid). False if
	 * there's nothing to mend or they're in a fight.
	 */
	public static boolean mend(ServerPlayer player) {
		CostumeDesign worn = Costume.worn(player);
		if (tears(player) == 0 || fighting(player)) {
			return false;
		}
		player.setAttached(Costume.WORN, worn.withIntegrity(1.0F).withBurnt(0));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER, SoundSource.PLAYERS, 1.0F, 1.2F);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.costume.mended"));
		return true;
	}

	/** What mending at the table costs: string and wool, each so many per stage torn (none for a whole costume). */
	public static java.util.List<CostumeNet.Need> mendCost(int tears) {
		return java.util.List.of(
			new CostumeNet.Need(s -> s.is(Items.STRING), MEND_STRING * tears, new ItemStack(Items.STRING)),
			new CostumeNet.Need(s -> s.is(ItemTags.WOOL), MEND_WOOL * tears, new ItemStack(Items.WOOL.pick(net.minecraft.world.item.DyeColor.WHITE))));
	}

	/** The Costume Table's Mend: yourself, for string and wool by how torn it is. */
	static void mendAtTable(ServerPlayer player) {
		int tears = tears(player);
		if (tears == 0) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.costume.mend_none"));
			return;
		}
		if (fighting(player)) {
			return;
		}
		java.util.List<CostumeNet.Need> cost = mendCost(tears);
		if (!player.hasInfiniteMaterials()) {
			for (CostumeNet.Need need : cost) {
				if (need.have(player) < need.count()) {
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.costume.mend_short", tears * MEND_STRING, tears * MEND_WOOL));
					return;
				}
			}
			for (CostumeNet.Need need : cost) {
				CostumeNet.take(player, need);
			}
		}
		mend(player);
	}
}
