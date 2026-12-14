package com.jaymoskingdoms.soulslike;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

/**
 * A wave of night rolling out from where the Night Prowler lands her Trinity in her second phase (Soulslike Weaponry's
 * {@code NightWaveEntity}): it sweeps along the ground, striking all in it every few ticks, for a moment.
 */
public class NightWave extends Drifter {
	static final int LIFE = 15, HIT_EVERY = 4, SOUND_EVERY = 10;

	public NightWave(EntityType<? extends NightWave> type, Level level) {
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
		level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, this.getX(), this.getY(0.5), this.getZ(), 6, this.getBbWidth() / 3.0, 0.3,
			this.getBbWidth() / 3.0, 0.0);
		level.sendParticles(ParticleTypes.SQUID_INK, this.getX(), this.getY(0.5), this.getZ(), 4, this.getBbWidth() / 3.0, 0.3, this.getBbWidth() / 3.0,
			0.0);
		if (this.tickCount % HIT_EVERY == 0) {
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(0.2), LivingEntity::isAlive)) {
				if (!this.spares(e)) {
					e.hurtServer(level, this.source(), this.damage());
				}
			}
		}
		if (this.tickCount % SOUND_EVERY == 0) {
			level.playSound(null, this.getX(), this.getY(), this.getZ(), Souls.MOONLIGHT_BIG, SoundSource.HOSTILE, 0.4F, 0.75F);
		}
	}
}
