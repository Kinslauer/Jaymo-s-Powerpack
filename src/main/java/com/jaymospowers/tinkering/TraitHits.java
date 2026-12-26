package com.jaymospowers.tinkering;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import slimeknights.tconstruct.library.tools.component.ModifierEntries;

/**
 * What our own materials' traits ({@link Trait}) do to a foe when a blow lands, or an arrow, bolt or thrown weapon that carries
 * them: a dragon's bone keeps its breath (Ember Marrow sets alight, Rime Marrow slows and chills, Venom Marrow poisons, Storm
 * Marrow now and then shocks), a deep tooth hits harder in the water, and null iron takes a magic boon off
 * ({@link StarMetals#nulling}).
 */
final class TraitHits {
	/** Per level: seconds alight; ticks slowed and freeze ticks added; ticks poisoned; the shock's chance and harm. */
	static final int EMBER_SECONDS = 3, RIME_TICKS = 60, RIME_FREEZE = 50, VENOM_TICKS = 70;
	static final float STORM_CHANCE = 0.2F, STORM_DAMAGE = 4.0F;
	/** Hooked: extra damage per level on anything in water. */
	static final float HOOKED_DAMAGE = 2.0F;

	/** Set while a trait's own damage lands, so it doesn't set the traits off again. */
	private static boolean landing;

	private TraitHits() {
	}

	static void init() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((target, source, baseDamage, damageTaken, blocked) -> {
			if (landing || blocked || damageTaken <= 0.0F || !target.isAlive() || !(source.getEntity() instanceof LivingEntity attacker)
				|| attacker == target || !(target.level() instanceof ServerLevel level)) {
				return;
			}
			landing = true;
			try {
				hit(level, target, attacker, source);
			} finally {
				landing = false;
			}
		});
	}

	/** How much of {@code trait} is in what struck: the weapon in hand, or what the shot carries with it. */
	private static int level(Trait trait, DamageSource source, LivingEntity attacker) {
		Entity direct = source.getDirectEntity();
		if (direct == attacker) {
			ItemStack held = attacker.getMainHandItem();
			return held.isEmpty() || ToolStats.isBroken(held) ? 0 : trait.level(held);
		}
		return direct == null ? 0 : ModifierEntries.get(direct).getLevel(trait.modifier);
	}

	private static void hit(ServerLevel level, LivingEntity target, LivingEntity attacker, DamageSource source) {
		int ember = level(Trait.EMBER_MARROW, source, attacker);
		if (ember > 0 && !target.fireImmune()) {
			target.igniteForSeconds(EMBER_SECONDS * ember);
		}
		int rime = level(Trait.RIME_MARROW, source, attacker);
		if (rime > 0) {
			target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, RIME_TICKS, Math.min(2, rime - 1)), attacker);
			target.setTicksFrozen(Math.min(target.getTicksRequiredToFreeze() + 60, target.getTicksFrozen() + RIME_FREEZE * rime));
		}
		int venom = level(Trait.VENOM_MARROW, source, attacker);
		if (venom > 0) {
			target.addEffect(new MobEffectInstance(MobEffects.POISON, VENOM_TICKS, Math.min(2, venom - 1)), attacker);
		}
		if (level(Trait.NULLING, source, attacker) > 0) {
			StarMetals.nulling(target, level);
		}
		int storm = level(Trait.STORM_MARROW, source, attacker);
		if (storm > 0 && level.getRandom().nextFloat() < STORM_CHANCE * storm) {
			target.damageCooldownTime = 0;
			target.hurtServer(level, level.damageSources().indirectMagic(attacker, attacker), STORM_DAMAGE);
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, target.getX(), target.getY() + target.getBbHeight() * 0.6, target.getZ(),
				14, 0.3, 0.4, 0.3, 0.2);
			level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 0.35F, 1.7F);
		}
		int hooked = level(Trait.HOOKED, source, attacker);
		if (hooked > 0 && target.isAlive() && target.isInWater()) {
			target.damageCooldownTime = 0;
			target.hurtServer(level, attacker instanceof Player player ? level.damageSources().playerAttack(player)
				: level.damageSources().mobAttack(attacker), hooked * HOOKED_DAMAGE);
		}
	}
}
