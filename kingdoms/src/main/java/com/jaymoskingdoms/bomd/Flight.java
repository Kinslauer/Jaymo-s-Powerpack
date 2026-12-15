package com.jaymoskingdoms.bomd;

import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * How the flying bosses (the Night Lich, the Nether Gauntlet) find their way: each tick a way that's free and keeps
 * them in the distance they want from their foe, a steering push toward it, and the drag of the air. After Bosses of Mass
 * Destruction's {@code ValidatedTargetSelector}, {@code VelocitySteering}, {@code CanMoveThrough}, {@code InDesiredRange}
 * and {@code VanillaCopies.travel} (LGPL-3.0, miyo6032).
 */
public final class Flight {
	private final Mob mob;
	private final double reaction;
	private Vec3 previous;

	public Flight(Mob mob, double reaction) {
		this.mob = mob;
		this.reaction = reaction;
		this.previous = this.randomWay();
	}

	private Vec3 randomWay() {
		Vec3 v = BomdMath.randVec(this.mob.getRandom());
		return v.lengthSqr() < 1.0E-4 ? BomdMath.X : v;
	}

	/** A point to steer toward, a little way off along a way that {@code valid} takes (it's given the way, of length one). */
	public Vec3 pick(Predicate<Vec3> valid) {
		Vec3 pos = this.mob.position();
		for (int i = 5; i < 200; i += 20) {
			Vec3 way = BomdMath.rotate(this.previous, this.randomWay(), this.mob.getRandom().nextDouble() * i);
			if (way.lengthSqr() > 1.0E-6 && valid.test(way.normalize())) {
				this.previous = way;
				return pos.add(way);
			}
		}
		this.previous = this.previous.reverse();
		return pos.add(this.previous);
	}

	/** Whether nothing solid or wet stands {@code reaction} blocks along {@code way}. */
	public boolean clear(Vec3 way) {
		Vec3 reach = way.scale(this.reaction).add(this.mob.getDeltaMovement());
		if (!this.mob.level().noCollision(this.mob, this.mob.getBoundingBox().move(reach))) {
			return false;
		}
		Vec3 from = this.mob.position().add(way);
		Vec3 to = this.mob.position().add(reach);
		return this.mob.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, this.mob)).getType() == HitResult.Type.MISS;
	}

	/** Whether going along {@code way} keeps it within {@code near}..{@code far} of {@code center} (or takes it back there). */
	public boolean inRange(Vec3 way, Vec3 center, double near, double far) {
		Vec3 ahead = this.mob.position().add(way.scale(this.reaction));
		double d = ahead.distanceTo(center);
		boolean tooClose = d < near, tooFar = d > far;
		boolean closer = center.subtract(this.mob.position()).dot(way) > 0;
		return tooClose && !closer || tooFar && closer || !tooFar && !tooClose;
	}

	/** The push toward {@code target}: at most {@code speed}, eased by {@code mass}. */
	public Vec3 steer(Vec3 target, double speed, double mass) {
		Vec3 to = target.subtract(this.mob.position());
		if (to.lengthSqr() < 1.0E-6) {
			return Vec3.ZERO;
		}
		return to.normalize().scale(speed).subtract(this.mob.getDeltaMovement()).scale(1.0 / mass);
	}

	/** Moves {@code e} by its own speed, slowed by the air (or water, or lava): what a flier does in place of walking. */
	public static void travel(LivingEntity e, Vec3 input, float friction) {
		if (e.isInWater()) {
			e.moveRelative(0.02F, input);
			e.move(MoverType.SELF, e.getDeltaMovement());
			e.setDeltaMovement(e.getDeltaMovement().scale(0.8));
		} else if (e.isInLava()) {
			e.moveRelative(0.02F, input);
			e.move(MoverType.SELF, e.getDeltaMovement());
			e.setDeltaMovement(e.getDeltaMovement().scale(0.5));
		} else {
			float f = e.onGround() ? e.level().getBlockState(BlockPos.containing(e.getX(), e.getY() - 1.0, e.getZ())).getBlock().getFriction() * friction : friction;
			float g = 0.16277137F / (f * f * f);
			e.moveRelative(e.onGround() ? 0.1F * g : 0.02F, input);
			e.move(MoverType.SELF, e.getDeltaMovement());
			e.setDeltaMovement(e.getDeltaMovement().scale(f));
		}
	}

	/** Turns {@code mob} to look at {@code at}, all at once. */
	public static void face(Mob mob, Vec3 at) {
		Vec3 d = at.subtract(mob.getEyePosition());
		float yaw = BomdMath.yaw(d);
		float pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
		mob.getLookControl().setLookAt(at.x, at.y, at.z);
		mob.setYRot(yaw);
		mob.setYHeadRot(yaw);
		mob.setYBodyRot(yaw);
		mob.setXRot(pitch);
	}
}
