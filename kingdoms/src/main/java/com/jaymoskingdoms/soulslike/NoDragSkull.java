package com.jaymoskingdoms.soulslike;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.hurtingprojectile.WitherSkull;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * A wither skull that never slows (Soulslike Weaponry's {@code NoDragWitherSkull}): the Night Prowler throws fans of them.
 * It flies straight at the speed it was thrown, and bursts by itself after a while. It is a vanilla wither skull in all else,
 * so it looks like one, and a saved one comes back as one.
 */
class NoDragSkull extends WitherSkull {
	static final int LIFE = 200;
	static final float BLAST = 1.0F;

	NoDragSkull(Level level, LivingEntity owner, Vec3 dir, double speed) {
		super(level, owner, dir);
		this.accelerationPower = 0.0;
		Vec3 motion = dir.normalize().scale(speed);
		this.setDeltaMovement(motion);
		this.setYRot((float) (Mth.atan2(motion.x, motion.z) * Mth.RAD_TO_DEG));
		this.setXRot((float) (Mth.atan2(motion.y, motion.horizontalDistance()) * Mth.RAD_TO_DEG));
	}

	@Override
	protected float getInertia() {
		return 1.0F;
	}

	@Override
	public void tick() {
		super.tick();
		if (this.tickCount > LIFE && this.level() instanceof ServerLevel level && !this.isRemoved()) {
			level.explode(this, this.getX(), this.getY(), this.getZ(), BLAST, false, Level.ExplosionInteraction.MOB);
			this.discard();
		}
	}
}
