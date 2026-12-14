package com.jaymoskingdoms.soulslike;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

/**
 * The Night Prowler's engulfing fog (Soulslike Weaponry's {@code FogEntity}): a bank of black smoke she breathes at her foe that
 * rolls on through everything, blinding all it passes over.
 */
public class Fog extends Drifter {
	static final int LIFE = 100, BLIND_TICKS = 80, SOUND_EVERY = 10;

	public Fog(EntityType<? extends Fog> type, Level level) {
		super(type, level);
	}

	@Override
	protected int life() {
		return LIFE;
	}

	@Override
	public void tick() {
		super.tick();
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		level.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY(0.5), this.getZ(), 30, this.getBbWidth() / 3.0, this.getBbHeight() / 3.0,
			this.getBbWidth() / 3.0, 0.0);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox(), LivingEntity::isAlive)) {
			if (!this.spares(e)) {
				e.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, BLIND_TICKS, 0));
			}
		}
		if (this.tickCount % SOUND_EVERY == 0) {
			level.playSound(null, this.getX(), this.getY(), this.getZ(), Souls.ENGULF, SoundSource.HOSTILE, 0.4F, 1.0F);
		}
	}
}
