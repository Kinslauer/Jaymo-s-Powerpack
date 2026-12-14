package com.jaymoskingdoms.soulslike;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

/**
 * The air itself catching fire where the Day Stalker points (Soulslike Weaponry's {@code AirCombustion}): unseen but for its
 * gathering flames, it bursts after its warmup; by day, or once he burns brightest, it sets what it strikes alight.
 */
public class AirCombustion extends Eruption {
	/** How long its fire burns on those it strikes (seconds), when it burns. */
	static final int BURN = 4;

	private boolean empowered;

	public AirCombustion(EntityType<? extends AirCombustion> type, Level level) {
		super(type, level);
	}

	static AirCombustion of(Level level, LivingEntity owner, float damage, float radius, int warmup, boolean empowered) {
		AirCombustion blast = new AirCombustion(Souls.AIR_COMBUSTION, level);
		blast.setup(owner, damage, radius, warmup);
		blast.empowered = empowered;
		return blast;
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level() instanceof ServerLevel level && !this.emerged()) {
			if (this.tickCount == 1) {
				level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.FIRE_AMBIENT, SoundSource.HOSTILE, 1.0F, 1.0F);
				level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.ZOMBIE_VILLAGER_CONVERTED, SoundSource.HOSTILE, 1.0F, 1.0F);
			}
			level.sendParticles(ParticleTypes.FLAME, this.getX(), this.getY(0.5), this.getZ(), 4, this.radius() / 2, this.radius() / 2,
				this.radius() / 2, 0.02);
		}
	}

	@Override
	protected void struck(LivingEntity victim, boolean hit) {
		if (hit && this.empowered) {
			victim.igniteForSeconds(BURN);
		}
	}

	@Override
	protected void burst(ServerLevel level) {
		level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.0F, 1.0F);
		double y = this.getY(0.5), r = this.radius() / 2;
		level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, this.getX(), y, this.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
		level.sendParticles(ParticleTypes.FLAME, this.getX(), y, this.getZ(), 80, r, r, r, 0.25);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), y, this.getZ(), 40, r, r, r, 0.1);
	}

	@Override
	protected void readAdditionalSaveData(net.minecraft.world.level.storage.ValueInput input) {
		super.readAdditionalSaveData(input);
		this.empowered = input.getBooleanOr("empowered", false);
	}

	@Override
	protected void addAdditionalSaveData(net.minecraft.world.level.storage.ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putBoolean("empowered", this.empowered);
	}
}
