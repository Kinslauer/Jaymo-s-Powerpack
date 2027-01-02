package com.jaymospowers.soulslike;

import com.jaymospowers.JaymosPowers;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.component.Weapon;
import net.minecraft.world.phys.Vec3;

/**
 * The bosses' weapons (their WeaponRegistry), with the old mod's stats and moves (its config's defaults). The Decaying
 * King drops the Ruinblade, the Day Stalker the Daybringer, which its Sovereign Soul makes the Empowered Daybringer.
 */
public final class BossArms {
	public static final TagKey<Item> CRIMSON_TOOL_MATERIALS = TagKey.create(Registries.ITEM, JaymosPowers.id("crimson_tool_materials"));
	/** Their crimson-ingot blades: 1984 uses, enchantability 8. */
	static final ToolMaterial CRIMSON = new ToolMaterial(BlockTags.INCORRECT_FOR_DIAMOND_TOOL, 1984, 10.0F, -1.0F, 8, CRIMSON_TOOL_MATERIALS);
	/** An ultra heavy weapon's strike stops a shield for this long (seconds). */
	static final float ULTRA_HEAVY_SHIELD = 5.0F;
	/** How long a held use must last for its full move (ticks). */
	static final int CHARGED = 10;

	public static Item RUINBLADE, DAYBRINGER, EMPOWERED_DAYBRINGER;

	private BossArms() {
	}

	static void init() {
		// the omnivamp's wait, one entry a player, else kept for everyone who ever swung it
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> OMNIVAMP.remove(handler.player.getUUID()));
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> OMNIVAMP.clear());
		RUINBLADE = weapon("ruinblade", Rarity.EPIC, CRIMSON, 11, 1.0F, true, new SoulsWeapon.Moves()
			.hold(BossArms::swordLeap)
			.hit(BossArms::ultraHeavy).hit(BossArms::omnivamp)
			.tip("ultra_heavy", 2).tip("sword_leap", 3).tip("omnivamp", 1));
		DAYBRINGER = weapon("daybringer", Rarity.EPIC, SoulsArms.MOONSTONE_OR_VERGLAS, 8, 1.6F, false, new SoulsWeapon.Moves()
			.hit(BossArms::blazingBlade).hit((p, s, t) -> Retribution.mark(s, t))
			.kill((p, s, v) -> Retribution.detonate(p, s, v, Retribution.DAYBRINGER))
			.tip("blazing_blade", 2).tip("retribution", 2));
		EMPOWERED_DAYBRINGER = weapon("empowered_daybringer", Rarity.EPIC, SoulsArms.MOONSTONE_OR_VERGLAS, 10, 1.2F, false, new SoulsWeapon.Moves()
			.hit(BossArms::blazingBlade).hit((p, s, t) -> Retribution.mark(s, t))
			.kill((p, s, v) -> Retribution.detonate(p, s, v, Retribution.EMPOWERED))
			.hold(BossArms::chaosStorm).ability(BossArms::veilOfFire).tick(Veil::tick)
			.tip("blazing_blade", 2).tip("retribution", 2).tip("chaos_storm", 2, MoonlightSword.fmt(CHAOS_STORM_MANA))
			.tip("veil_of_fire", 3, MoonlightSword.fmt(VEIL_MANA)));
	}

	private static Item weapon(String id, Rarity rarity, ToolMaterial material, int damage, float speed, boolean ultraHeavy, SoulsWeapon.Moves moves) {
		return SoulsLevel.melee(Soulslike.item(id, p -> new SoulsWeapon(p, moves), p -> {
			Item.Properties q = p.sword(material, damage, speed - SoulsArms.BASE_SPEED).rarity(rarity).fireResistant();
			return ultraHeavy ? q.component(DataComponents.WEAPON, new Weapon(1, ULTRA_HEAVY_SHIELD)) : q;
		}));
	}

	// ---- shared moves ----

	/** Ultra heavy (their UltraHeavy): a strike while strong (Strength) quickens the arm (Haste II, 10 s). */
	static void ultraHeavy(ServerPlayer player, ItemStack stack, LivingEntity target) {
		if (player.hasEffect(MobEffects.STRENGTH)) {
			player.addEffect(new MobEffectInstance(MobEffects.HASTE, 200, 1));
		}
	}

	/** Blazing Blade: a strike sets the foe alight, longer with each level. */
	static void blazingBlade(ServerPlayer player, ItemStack stack, LivingEntity target) {
		target.igniteForSeconds(SoulsLevel.scaled(stack, 4.0F, 1.0F));
	}

	// ---- the Ruinblade ----

	/** The Ruinblade's ground blast (their Darkin Blade's): radius 3 + 1.75 a ten blocks' fall, a fifth of the fall in damage, a tenth healed. */
	static final SoulsFall.Blast RUIN_BLAST = new SoulsFall.Blast(3.0F, 1.75F, 100.0F, 0.04F, 1.25F, 100.0F, 0.2F, 0.1F, ParticleTypes.FLAME);
	/** Omnivamp's next heal per player (game time). */
	private static final Map<UUID, Long> OMNIVAMP = new HashMap<>();

	/**
	 * Sword Leap: held and let go, a leap forward whose landing blasts the ground (Calculated Fall); let go early, the blast
	 * at once. 12 damage (+2 a level), a cooldown of 7.5 s (less a level), a quarter less for the leap.
	 */
	static boolean swordLeap(ServerPlayer player, ItemStack stack, int held) {
		float power = SoulsLevel.scaled(stack, 12.0F, 2.0F);
		int cooldown = Math.max(40, 150 - 15 * SoulsLevel.of(stack));
		if (held >= CHARGED) {
			Vec3 look = player.getLookAngle();
			player.push(look.x, 1.0, look.z);
			player.needsSync = true;
			player.syncVelocity = true;
			SoulsFall.leap(player, stack, RUIN_BLAST, power, 600);
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 1.0F, 0.8F);
			cooldown = Math.round(cooldown * 0.75F);
		} else {
			SoulsFall.detonate(player, RUIN_BLAST, power, 0.0F);
		}
		player.getCooldowns().addCooldown(stack, player.isCreative() ? 10 : cooldown);
		stack.hurtAndBreak(3, player, SoulsWeapon.slot(player, stack));
		return true;
	}

	/** Omnivamp: a strike heals 4 (+0.5 a level), at most every 2.5 s (less a level). */
	static void omnivamp(ServerPlayer player, ItemStack stack, LivingEntity target) {
		long now = player.level().getGameTime();
		Long next = OMNIVAMP.get(player.getUUID());
		if (next != null && now < next) {
			return;
		}
		player.heal(SoulsLevel.scaled(stack, 4.0F, 0.5F));
		OMNIVAMP.put(player.getUUID(), now + Math.max(10, 50 - 8 * SoulsLevel.of(stack)));
	}

	// ---- the Daybringers ----

	/** Chaos Storm's mana, and the Veil of Fire's. */
	static final float CHAOS_STORM_MANA = 25.0F, VEIL_MANA = 20.0F;

	/**
	 * Chaos Storm: held and let go, 20 (+3 a level) of the Day Stalker's flame pillars rise around the holder, one after
	 * another, 15 damage (+3 a level) each, and the holder is kept from burning (Fire Resistance, 15 s).
	 */
	static boolean chaosStorm(ServerPlayer player, ItemStack stack, int held) {
		if (held < CHARGED || !SoulsMagic.pay(player, CHAOS_STORM_MANA)) {
			return false;
		}
		int lvl = SoulsLevel.of(stack);
		int pillars = 20 + 3 * lvl;
		float damage = 15.0F + 3.0F * lvl;
		for (int i = 0; i < pillars; i++) {
			double x = player.getBlockX() + player.getRandom().nextInt(24) - 12 + 0.5;
			double z = player.getBlockZ() + player.getRandom().nextInt(24) - 12 + 0.5;
			SoulsMagic.flamePillar(player, x, player.getBlockY(), z, damage, 1.5F, i * 2);
		}
		player.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 300, 0));
		player.getCooldowns().addCooldown(stack, player.isCreative() ? 10 : Math.max(100, 180 - 40 * lvl));
		stack.hurtAndBreak(1, player, SoulsWeapon.slot(player, stack));
		return true;
	}

	/** Veil of Fire (the ability key): the Daybringer's blast bursts from the holder, then a veil of fire burns all close by. */
	static boolean veilOfFire(ServerPlayer player, ItemStack stack) {
		if (!SoulsMagic.pay(player, VEIL_MANA)) {
			return false;
		}
		int lvl = SoulsLevel.of(stack);
		Retribution.blast(player, stack, player, Retribution.EMPOWERED);
		Veil.wear(player, 200 + 20 * lvl, (int) (0.6F * lvl));
		player.getCooldowns().addCooldown(stack, player.isCreative() ? 10 : Math.max(100, 180 - 40 * lvl));
		return true;
	}

	/**
	 * Meridia's Retribution (their effect): each strike on the undead stacks it (1, +0.4 a level, for 4 s); one killed with it
	 * may burst ({@code 1 - 0.75^stacks}), burning and striking the undead round it and putting them to flight.
	 * Held per foe here, not as an effect. TODO: their Fear effect isn't ported; Slowness II and Weakness stand in for it.
	 */
	static final class Retribution {
		record Blast(float range, float fire, float firePerLevel, float damage, float damagePerLevel, int fear) {
		}

		static final Blast DAYBRINGER = new Blast(10.0F, 4.0F, 1.5F, 10.0F, 4.0F, 80);
		static final Blast EMPOWERED = new Blast(10.0F, 4.0F, 1.5F, 15.0F, 6.0F, 100);
		static final int LASTS = 80;
		private static final Map<LivingEntity, long[]> MARKS = new WeakHashMap<>();

		static void mark(ItemStack stack, LivingEntity target) {
			if (!target.is(EntityTypeTags.UNDEAD)) {
				return;
			}
			long now = target.level().getGameTime();
			long[] mark = MARKS.get(target);
			int add = (int) (1 + 0.4F * SoulsLevel.of(stack));
			int stacks = mark != null && mark[1] >= now ? (int) mark[0] + add : add;
			MARKS.put(target, new long[] {stacks, now + LASTS});
		}

		static void detonate(ServerPlayer player, ItemStack stack, LivingEntity victim, Blast blast) {
			long[] mark = MARKS.remove(victim);
			if (mark == null || mark[1] < victim.level().getGameTime()) {
				return;
			}
			if (victim.getRandom().nextDouble() < 1.0 - Math.pow(0.75, mark[0])) {
				blast(player, stack, victim, blast);
			}
		}

		static void blast(ServerPlayer player, ItemStack stack, LivingEntity at, Blast blast) {
			if (!(player.level() instanceof ServerLevel level)) {
				return;
			}
			int lvl = SoulsLevel.of(stack);
			level.sendParticles(ParticleTypes.FLAME, at.getX(), at.getEyeY() - 0.25, at.getZ(), 300, 1.5, 1.5, 1.5, 0.3);
			level.sendParticles(ParticleTypes.END_ROD, at.getX(), at.getY(), at.getZ(), 80, 1.0, 0.2, 1.0, 0.4);
			level.playSound(null, at.getX(), at.getY(), at.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 2.0F, 1.2F);
			for (LivingEntity hit : level.getEntitiesOfClass(LivingEntity.class, at.getBoundingBox().inflate(blast.range()),
				e -> e != player && e != at && e.isAlive() && e.is(EntityTypeTags.UNDEAD))) {
				hit.igniteForSeconds(blast.fire() + blast.firePerLevel() * lvl);
				hit.hurtServer(level, level.damageSources().explosion(null, player), blast.damage() + blast.damagePerLevel() * lvl);
				hit.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, blast.fear(), 1), player);
				hit.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, blast.fear(), 0), player);
			}
		}
	}

	/**
	 * Veil of Fire (their effect): for a while, everything at arm's reach round the wearer is burnt and set alight, faster
	 * and harder with its strength. Held per player here, kept going by the Empowered Daybringer they carry. TODO: not an
	 * effect yet (another helper may port the Soulslike effects).
	 */
	static final class Veil {
		private record Worn(long until, int amp) {
		}

		private static final Map<UUID, Worn> WORN = new HashMap<>();

		static void wear(ServerPlayer player, int ticks, int amp) {
			WORN.put(player.getUUID(), new Worn(player.level().getGameTime() + ticks, amp));
		}

		static void tick(ServerPlayer player, ItemStack stack, boolean held) {
			Worn worn = WORN.get(player.getUUID());
			if (worn == null || !(player.level() instanceof ServerLevel level)) {
				return;
			}
			long now = level.getGameTime();
			if (now > worn.until()) {
				WORN.remove(player.getUUID());
				return;
			}
			int every = Math.max(1, 30 >> worn.amp());
			if (now % every != 0) {
				return;
			}
			level.sendParticles(ParticleTypes.FLAME, player.getX(), player.getY() + 1.0, player.getZ(), 12, 0.9, 0.6, 0.9, 0.02);
			for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(1.5),
				e -> e != player && e.isAlive() && !e.isAlliedTo(player))) {
				near.hurtServer(level, level.damageSources().inFire(), 2.0F + worn.amp());
				near.igniteForSeconds(2.0F + worn.amp());
			}
		}
	}
}
