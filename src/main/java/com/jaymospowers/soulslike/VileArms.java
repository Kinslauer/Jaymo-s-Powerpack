package com.jaymospowers.soulslike;

import com.jaymospowers.core.wounds.Bleeding;
import com.jaymospowers.core.wounds.BodyPart;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalEntityTypeTags;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Soulslike cruel arms (their WeaponRegistry), with the old mod's stats and moves: the Razor of Ruin, the Spinning
 * Bonesaw, Bloodlust and the Sword of the Nightlord.
 */
public final class VileArms {
	/** Each bite of the held saw: this share of a full blow (it bites five times a second, and every bite lands). */
	private static final float SAW_SHARE = 0.4F;

	public static Item RAZOR_OF_RUIN, SPINNING_BONESAW, BLOODLUST, SWORD_OF_THE_NIGHTLORD;

	private VileArms() {
	}

	static void init() {
		RAZOR_OF_RUIN = weapon("razor_of_ruin", Rarity.EPIC, SoulsArms.MOONSTONE_OR_VERGLAS, 6, 2.0F, new SoulsWeapon.Moves()
			.bonus(VileArms::missingHealth).hit(VileArms::banish).tip("ruin", 2));
		SPINNING_BONESAW = weapon("spinning_bonesaw", Rarity.EPIC, DarkArms.IRON_BLOCK, 8, 1.6F, new SoulsWeapon.Moves()
			.hold(VileArms::sawStop).pose(ItemUseAnimation.BLOCK).tick(VileArms::sawing).tip("bleed", 1).tip("sawblade", 1));
		BLOODLUST = weapon("bloodlust", Rarity.RARE, DarkArms.IRON_BLOCK, 7, 1.6F, new SoulsWeapon.Moves()
			.ability(VileArms::bloodRite).tip("bleed", 1).tip("blood_rite", 1));
		SWORD_OF_THE_NIGHTLORD = weapon("sword_of_the_nightlord", Rarity.EPIC, SoulsArms.MOONSTONE_OR_VERGLAS, 10, 1.2F, new SoulsWeapon.Moves()
			.bonus((p, s, t) -> afflicted(t) ? 2.0F : 0.0F).hit(HolyArms::spellblade).hit(VileArms::affliction)
			.tip("spellblade", 1).tip("nightlord", 2));
	}

	private static Item weapon(String id, Rarity rarity, ToolMaterial material, int damage, float speed, SoulsWeapon.Moves moves) {
		return SoulsLevel.melee(Soulslike.item(id, p -> new SoulsWeapon(p, moves),
			p -> p.sword(material, damage, speed - SoulsArms.BASE_SPEED).rarity(rarity).fireResistant()));
	}

	static boolean spared(LivingEntity target) {
		return target.is(ConventionalEntityTypeTags.BOSSES) || target instanceof Player;
	}

	// ---- the Razor of Ruin ----

	/**
	 * Ruin: a strike may (half the time on a foe of 50 health or less, else 15%) cut for three quarters of the health it
	 * has lost (half on a player), up to 30 more.
	 */
	static float missingHealth(ServerPlayer player, ItemStack stack, LivingEntity target) {
		float chance = target.getMaxHealth() <= 50.0F ? 0.5F : 0.15F;
		if (target.is(ConventionalEntityTypeTags.BOSSES) || player.getRandom().nextFloat() >= chance) {
			return 0.0F;
		}
		float missing = target.getMaxHealth() - target.getHealth();
		return Math.min(30.0F, missing * (target instanceof Player ? 0.5F : 0.75F));
	}

	/** Ruin's other edge: rarely (2% on a foe of 50 health or less, else 0.5%), it slays outright; never a boss or a player. */
	static void banish(ServerPlayer player, ItemStack stack, LivingEntity target) {
		float chance = target.getMaxHealth() <= 50.0F ? 0.0198F : 0.005F;
		if (target.isAlive() && !spared(target) && player.getRandom().nextFloat() < chance && player.level() instanceof ServerLevel level) {
			target.hurtServer(level, level.damageSources().genericKill(), Float.MAX_VALUE);
			level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, target.getX(), target.getY(0.5), target.getZ(), 30, 0.4, 0.6, 0.4, 0.05);
		}
	}

	// ---- the Spinning Bonesaw ----

	/** Sawblade (held): the blade spins, cutting all ahead within 5 blocks, 5 damage (+1 a level) and a bleeding wound. */
	static void sawing(ServerPlayer player, ItemStack stack, boolean held) {
		if (!player.isUsingItem() || player.getUseItem() != stack || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		int lvl = SoulsLevel.of(stack);
		if (player.getTicksUsingItem() > 100 + 20 * lvl) {
			player.releaseUsingItem();
			return;
		}
		if (player.tickCount % 4 != 0) {
			return;
		}
		Vec3 eye = player.getEyePosition();
		Vec3 end = eye.add(player.getLookAngle().scale(5.0));
		for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, new AABB(eye, end).inflate(1.0),
			e -> e != player && e.isAlive() && !e.isAlliedTo(player))) {
			victim.damageCooldownTime = 0;
			if (victim.hurtServer(level, level.damageSources().playerAttack(player), (5.0F + lvl) * SAW_SHARE)) {
				KnightArms.shove(victim, player, 0.25);
				Bleeding.openStruck(victim, BodyPart.BODY, false);
			}
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GRINDSTONE_USE, SoundSource.PLAYERS, 0.4F, 1.6F);
	}

	/** Letting the saw go: it rests 5 s (less a level). */
	static boolean sawStop(ServerPlayer player, ItemStack stack, int held) {
		int lvl = SoulsLevel.of(stack);
		player.getCooldowns().addCooldown(stack, player.isCreative() ? 5 : Math.max(10, 100 - 10 * lvl));
		stack.hurtAndBreak(1, player, SoulsWeapon.slot(player, stack));
		return true;
	}

	// ---- Bloodlust ----

	/**
	 * Blood Rite (the ability key): you cut yourself, 4 damage and a bleeding wound, for Strength II over 20 s. TODO: their
	 * Bloodthirsty effect isn't ported; the rite gives only the Strength until it is.
	 */
	static boolean bloodRite(ServerPlayer player, ItemStack stack) {
		if (!(player.level() instanceof ServerLevel level)) {
			return false;
		}
		player.hurtServer(level, level.damageSources().magic(), 4.0F);
		Bleeding.openStruck(player, BodyPart.LEFT_ARM, false);
		player.addEffect(new MobEffectInstance(MobEffects.STRENGTH, 400, 1));
		level.sendParticles(net.minecraft.core.particles.ParticleTypes.DAMAGE_INDICATOR, player.getX(), player.getY(1.0), player.getZ(), 8, 0.3, 0.3,
			0.3, 0.1);
		player.getCooldowns().addCooldown(stack, player.isCreative() ? 10 : 400);
		return true;
	}

	// ---- the Sword of the Nightlord ----

	static boolean afflicted(LivingEntity target) {
		for (MobEffectInstance effect : target.getActiveEffects()) {
			if (effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) {
				return true;
			}
		}
		return target.isOnFire();
	}

	/**
	 * The Nightlord's curse: each strike lays one affliction at random: bleeding, poison, chain lightning, withering,
	 * frost, fire, a crippling, decay of armour, or blight. TODO: their Permafrost (frost) is a vanilla freeze and
	 * Slowness here, and their Decay and Blight are SoulsArms' own (KnightArms).
	 */
	static void affliction(ServerPlayer player, ItemStack stack, LivingEntity target) {
		if (!target.isAlive()) {
			return;
		}
		switch (player.getRandom().nextInt(9)) {
			case 0 -> Bleeding.openStruck(target, BodyPart.BODY, false);
			case 1 -> target.addEffect(new MobEffectInstance(MobEffects.POISON, 160, 2), player);
			case 2 -> RelicArms.chain(player, target, 2.25 + 0.8 * SoulsLevel.of(stack), 5.0F + 2.0F * SoulsLevel.of(stack));
			case 3 -> target.addEffect(new MobEffectInstance(MobEffects.WITHER, 120, 1), player);
			case 4 -> {
				target.setTicksFrozen(Math.max(target.getTicksFrozen(), target.getTicksRequiredToFreeze() + 100));
				target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 100, 1), player);
			}
			case 5 -> target.igniteForSeconds(10.0F);
			case 6 -> {
				target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 200, 1), player);
				target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 200, 0), player);
				target.addEffect(new MobEffectInstance(MobEffects.MINING_FATIGUE, 200, 0), player);
			}
			case 7 -> {
				for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
					ItemStack armour = target.getItemBySlot(slot);
					if (target instanceof Player && !armour.isEmpty()) {
						armour.hurtAndBreak(10, target, slot);
					}
				}
			}
			default -> KnightArms.blight(target, 3, 200);
		}
	}
}
