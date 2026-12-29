package com.jaymospowers.wreaths;

import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.fx.MagicFx;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Ochre Avarice, the blood wreath: it takes. Blood is one of the forbidden arts, so its powers are a crime where a realm's people see them
 * ({@link SigilWreaths#cast}).
 * <ul>
 * <li><b>Covet</b>: everything lying about near you comes to you, but not what another player threw down or died with.</li>
 * <li><b>Plunder</b>: hurts one foe and takes something off them: out of their pockets, or what's in their hand. Never off a player.</li>
 * <li><b>Hoard</b>: two golden echoes of those it has had before fight for you a while ({@link WreathAllies}).</li>
 * <li><b>Grasp</b>: a rope of blood hauls one foe to you.</li>
 * </ul>
 */
final class AvariceWreath implements WreathKit {
	static final String COVET = "wreath_avarice_covet", PLUNDER = "wreath_avarice_plunder", HOARD = "wreath_avarice_hoard", GRASP = "wreath_avarice_grasp";
	static final int COLOR = SigilWreath.AVARICE.color, BLOOD = 0x8E1B0E;

	// ---- tuning ----
	static final double COVET_RADIUS = 18.0, PLUNDER_REACH = 16.0, GRASP_REACH = 24.0;
	static final float PLUNDER_DAMAGE = 6.0F;
	static final int ECHOES = 2, HOARD_TICKS = 600;
	/** What lies this near (blocks) where another player died, for this long after (ticks), is theirs. */
	static final double GRAVE = 8.0;
	static final long GRAVE_TICKS = 20L * 60 * 10;
	/** On a mob whose hand it has emptied: once is all. */
	private static final String TAKEN = "jaymospowers.wreath_plundered";

	private record Grave(UUID who, ServerLevel level, Vec3 at, long until) {
	}

	private static final List<Grave> GRAVES = new ArrayList<>();

	@Override
	public List<String> moves() {
		return List.of(COVET, PLUNDER, HOARD, GRASP);
	}

	@Override
	public int cost(String move) {
		return switch (move) {
			case COVET -> 16;
			case PLUNDER -> 26;
			case HOARD -> 60;
			default -> 18;
		};
	}

	@Override
	public String idle(String move) {
		return COVET.equals(move) ? "message.jaymospowers.sigil_wreath.nothing_lies" : WreathKit.super.idle(move);
	}

	@Override
	public boolean cast(Cast cast, String move) {
		return switch (move) {
			case COVET -> covet(cast);
			case PLUNDER -> plunder(cast);
			case HOARD -> hoard(cast);
			case GRASP -> grasp(cast);
			default -> false;
		};
	}

	/** {@code player} died here: what falls is theirs for a while. */
	static void died(ServerPlayer player) {
		long now = player.level().getGameTime();
		GRAVES.removeIf(grave -> grave.level.getGameTime() >= grave.until);
		GRAVES.add(new Grave(player.getUUID(), player.level(), player.position(), now + GRAVE_TICKS));
	}

	static void clear() {
		GRAVES.clear();
	}

	private static boolean theirs(ServerPlayer player, Entity thing) {
		if (thing instanceof ItemEntity item && item.getOwner() instanceof ServerPlayer thrower && thrower != player) {
			return true;
		}
		for (Grave grave : GRAVES) {
			if (!grave.who.equals(player.getUUID()) && grave.level == thing.level() && thing.level().getGameTime() < grave.until && grave.at.distanceToSqr(thing.position()) <= GRAVE * GRAVE) {
				return true;
			}
		}
		return false;
	}

	private static boolean covet(Cast cast) {
		ServerPlayer player = cast.player();
		ServerLevel level = cast.level();
		double radius = COVET_RADIUS * Math.min(1.0F, cast.strength());
		Vec3 at = player.position();
		int drawn = 0;
		for (Entity thing : level.getEntities(player, new AABB(at, at).inflate(radius), e -> (e instanceof ItemEntity || e instanceof ExperienceOrb) && e.isAlive())) {
			if (thing.position().distanceTo(at) > radius || theirs(player, thing) || thing.getDeltaMovement().y > 1.0) {
				continue;
			}
			if (drawn++ < 12) {
				MagicFx.stroke(level, thing.position().add(0.0, 0.2, 0.0), WreathWork.chest(player), 0.12F, COLOR);
			}
			thing.snapTo(at.x, at.y + 0.3, at.z);
			thing.setDeltaMovement(Vec3.ZERO);
		}
		if (drawn == 0) {
			return false;
		}
		MagicFx.ring(level, at.add(0.0, 0.1, 0.0), 3.0F, COLOR);
		WreathWork.sound(level, at, SoundEvents.ITEM_PICKUP, 0.8F, 0.6F);
		WreathWork.sound(level, at, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.8F, 0.7F);
		return true;
	}

	private static boolean plunder(Cast cast) {
		ServerPlayer player = cast.player();
		LivingEntity mark = WreathWork.mark(player, PLUNDER_REACH);
		if (mark == null) {
			return false;
		}
		ServerLevel level = cast.level();
		// (their pockets first, while they're on their feet)
		take(player, mark);
		mark.hurtServer(level, WreathWork.magic(player), PLUNDER_DAMAGE * cast.strength());
		WreathWork.give(mark, player, MobEffects.WEAKNESS, Math.round(100 * cast.strength()), 0);
		plundered(level, WreathWork.chest(player), mark);
		return true;
	}

	/** What's seen and heard of something taken off {@code mark} and gone to {@code to}, whoever's hands those are. */
	static void plundered(ServerLevel level, Vec3 to, LivingEntity mark) {
		Vec3 from = mark.getBoundingBox().getCenter();
		MagicFx.stroke(level, from, to, new Vec3(0.0, 0.8, 0.0), 0.2F, BLOOD, 12);
		MagicFx.stroke(level, from, to, new Vec3(0.0, -0.4, 0.0), 0.12F, COLOR, 12);
		WreathWork.motes(level, mark, COLOR, 8);
		WreathWork.sound(level, from, SoundEvents.PLAYER_ATTACK_CRIT, 0.8F, 0.7F);
		WreathWork.sound(level, to, SoundEvents.CHAIN_BREAK, 0.7F, 1.4F);
	}

	/** Something out of {@code mark}'s pockets (Kingdoms' people, by its own thieving and its own law), or else what a mob holds. */
	private static void take(ServerPlayer player, LivingEntity mark) {
		if (Boolean.TRUE.equals(KingdomsCompat.call("Pickpocket", "liftBySpirit", new Class<?>[] {ServerPlayer.class, LivingEntity.class}, false, player, mark))) {
			return;
		}
		if (!(mark instanceof Mob mob) || WreathWork.boss(mob) || mob.entityTags().contains(TAKEN)) {
			return;
		}
		ItemStack held = mob.getMainHandItem();
		if (held.isEmpty()) {
			return;
		}
		mob.addTag(TAKEN);
		ItemStack got = held.copy();
		mob.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		player.getInventory().placeItemBackInInventory(got, net.minecraft.util.Prediction.SERVER_ONLY);
		WreathWork.sound(player.level(), player.position(), SoundEvents.ITEM_PICKUP, 0.6F, 0.8F);
	}

	private static boolean hoard(Cast cast) {
		WreathAllies.call(cast.player(), SigilWreath.AVARICE, ECHOES, Math.round(HOARD_TICKS * cast.strength()), slot -> new ItemStack(switch (slot) {
			case HEAD -> Items.GOLDEN_HELMET;
			case CHEST -> Items.GOLDEN_CHESTPLATE;
			case LEGS -> Items.GOLDEN_LEGGINGS;
			case FEET -> Items.GOLDEN_BOOTS;
			case MAINHAND -> Items.GOLDEN_SWORD;
			default -> Items.AIR;
		}));
		Vec3 at = cast.player().position();
		MagicFx.sigil(cast.level(), at.add(0.0, 0.05, 0.0), 2.6F, COLOR, 40);
		WreathWork.sound(cast.level(), at, SoundEvents.ARMOR_EQUIP_GOLD.value(), 1.2F, 0.7F);
		WreathWork.sound(cast.level(), at, SoundEvents.BELL_RESONATE, 0.5F, 1.2F);
		return true;
	}

	private static boolean grasp(Cast cast) {
		ServerPlayer player = cast.player();
		LivingEntity mark = WreathWork.aimed(player, GRASP_REACH, e -> WreathWork.fair(player, e) && !WreathWork.boss(e));
		if (mark == null) {
			return false;
		}
		haul(cast.level(), WreathWork.chest(player), player.position(), mark, cast.strength());
		return true;
	}

	/** The rope from {@code from} hauls {@code mark} to {@code feet}, whoever holds the end of it. */
	static void haul(ServerLevel level, Vec3 from, Vec3 feet, LivingEntity mark, float strength) {
		Vec3 off = feet.subtract(mark.position());
		double far = off.horizontalDistance(), pull = Math.min(2.4, 0.35 + far * 0.16) * (0.5 + 0.5 * Math.min(1.0F, strength));
		Vec3 way = far < 0.1 ? Vec3.ZERO : off.multiply(1.0, 0.0, 1.0).normalize();
		mark.stopRiding();
		mark.setDeltaMovement(way.x * pull, Math.clamp(0.25 + off.y * 0.1, 0.2, 0.9), way.z * pull);
		mark.syncVelocity = true;
		Vec3 to = mark.getBoundingBox().getCenter();
		MagicFx.stroke(level, from, to, new Vec3(0.0, 0.5, 0.0), 0.24F, BLOOD, 12);
		MagicFx.beam(level, from, to, 0.06F, COLOR, 9);
		WreathWork.sound(level, from, SoundEvents.FISHING_BOBBER_RETRIEVE, 1.0F, 0.5F);
		WreathWork.sound(level, to, SoundEvents.CHAIN_HIT, 1.0F, 0.7F);
	}
}
