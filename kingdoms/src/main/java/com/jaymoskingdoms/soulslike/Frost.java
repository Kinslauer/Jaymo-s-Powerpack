package com.jaymoskingdoms.soulslike;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Frost for the Rime Giant and the Rime Spectre, in place of Soulslike Weaponry's Freezing (an effect that comes with
 * Powers): frost that creeps over them as powder snow's does, and slows them while it lasts; and the old mod's ice
 * explosion, a burst of shattering ice that hurts and freezes whoever stands in it.
 */
final class Frost {
	/** How much frost (ticks) each tick of chill builds, by strength. */
	static final int BUILD = 4;

	private Frost() {
	}

	/** Chills `e` for `ticks` at `strength` (0 and up): frost builds on them toward freezing, and they're slowed. */
	static void chill(LivingEntity e, int ticks, int strength) {
		if (!e.canFreeze()) {
			return;
		}
		int frost = Math.min(e.getTicksRequiredToFreeze(), e.getTicksFrozen() + BUILD * (strength + 1));
		e.setTicksFrozen(Math.max(e.getTicksFrozen(), frost));
		e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ticks, strength, false, true));
	}

	/** A burst of ice at `pos`, `reach` round it: `damage` and a long chill to all in it but `spared`. */
	static void burst(ServerLevel level, BlockPos pos, @Nullable Entity spared, float damage, int strength, double reach) {
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(pos).inflate(reach), LivingEntity::isAlive)) {
			if (e == spared) {
				continue;
			}
			e.hurtServer(level, level.damageSources().freeze(), damage);
			chill(e, 200, strength);
		}
		shatter(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 300);
	}

	/** Ice shattering: snowflakes and ice shards everywhere, and breaking glass. */
	static void shatter(ServerLevel level, double x, double y, double z, int count) {
		level.sendParticles(ParticleTypes.SNOWFLAKE, x, y, z, count, 0.8, 0.8, 0.8, 0.15);
		level.sendParticles(ParticleTypes.ITEM_SNOWBALL, x, y, z, count / 3, 0.8, 0.8, 0.8, 0.2);
		level.playSound(null, x, y, z, SoundEvents.GLASS_BREAK, SoundSource.HOSTILE, 1.0F, 1.0F);
		level.playSound(null, x, y, z, SoundEvents.GLASS_BREAK, SoundSource.HOSTILE, 1.0F, 0.5F);
	}
}
