package com.jaymoskingdoms.soulslike;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Two spirals of light and dark winding up where the Night Prowler calls up her dead, or where one of her skulls ended a life
 * (Soulslike Weaponry's {@code DeathSpiralEntity}): drawn by the client, a few steps a tick, till both have wound out.
 */
public class DeathSpiral extends Drifter {
	/** Steps drawn a tick, the steps in each spiral (one every two degrees), and its radius. */
	static final int STEPS_PER_TICK = 4, STEPS = 180;
	static final float RADIUS = 1.0F;
	/** How far the second spiral may stray up or down (it follows a tangent, which runs off to nothing). */
	static final double REACH = 4.0;

	public DeathSpiral(EntityType<? extends DeathSpiral> type, Level level) {
		super(type, level);
	}

	@Override
	protected int life() {
		return STEPS / STEPS_PER_TICK + 1;
	}

	@Override
	public void tick() {
		super.tick();
		if (!this.level().isClientSide()) {
			return;
		}
		Vec3 at = this.position();
		for (int k = 0; k < STEPS_PER_TICK; k++) {
			int step = (this.tickCount - 1) * STEPS_PER_TICK + k;
			if (step < 0 || step >= STEPS) {
				continue;
			}
			double theta = Math.toRadians(step * 2.0);
			double x = at.x + RADIUS * Math.cos(theta), z = at.z + RADIUS * Math.sin(theta);
			this.level().addParticle(ParticleTypes.END_ROD, x, at.y + theta, z, 0.0, 0.0, 0.0);
			double up = RADIUS * Math.tan(theta);
			if (Math.abs(up) <= REACH) {
				this.level().addParticle(ParticleTypes.SQUID_INK, x, at.y + 3.0 + up, z, 0.0, 0.0, 0.0);
			}
		}
	}
}
