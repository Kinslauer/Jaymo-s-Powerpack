package com.jaymospowers.client;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-19), carried to the cells sitting on a guard's head: "when you are carried you need to be ragdolled
 * overshoulder". His pick c2: a real physics ragdoll, hips over the shoulder, head, arms and legs swinging with physics.
 * <p>
 * A limp body over a shoulder ({@code Carry.FIREMAN}) gets a pendulum for each of its legs, arms and head, stepped every
 * client tick: gravity pulls each back to hanging straight down, the carrier's changes of pace and turns throw them about
 * (a start swings them back, a stop forward, a turn out to the side), every footstep jolts them, and the arms and head,
 * which hang from the shoulders, are swung again by the body's own sway over the shoulder ({@code CarryClient}'s spring).
 * Each limb has its own length (how slowly it swings), damping and reach, so they swing apart and settle at their own
 * pace. Angles are radians, in the world: toward the carrier's back ({@code back}) and toward their left ({@code left}).
 */
final class LimpLimbs {
	/** The limbs, in order: right leg, left leg, right arm, left arm, head. */
	static final int LIMBS = 5;
	/** Each limb's pull back to hanging (gravity over its length: a short limb swings quicker), a tick. */
	static final float[] PULL = {0.07F, 0.075F, 0.11F, 0.105F, 0.2F};
	/** How much of its swing each keeps a tick. */
	static final float[] DAMPING = {0.93F, 0.93F, 0.91F, 0.91F, 0.82F};
	/** How far each may swing (radians), toward the back and front, and to either side. */
	static final float[] REACH = {1.0F, 1.0F, 1.25F, 1.25F, 0.6F};
	static final float[] REACH_SIDE = {0.55F, 0.55F, 0.8F, 0.8F, 0.45F};
	/** How hard a change of the carrier's pace or a turn throws them (per block/tick², per degree a tick). */
	static final float SHOVE = 6.5F, TURN = 0.006F;
	/** A footstep's jolt (radians a tick), and how much the body's sway over the shoulder swings the arms and head. */
	static final float STEP = 0.035F, SWAY_COUPLE = 0.9F;

	/** Per body: angles (back, left) per limb, their speeds, last tick's angles; the carrier's last pace and facing; the sway. */
	private static final class Limp {
		final float[] angle = new float[LIMBS * 2];
		final float[] speed = new float[LIMBS * 2];
		final float[] angleO = new float[LIMBS * 2];
		double vx, vz;
		float yaw;
		float swayBack, swayLeft;
		boolean started;
	}

	private static final Map<Integer, Limp> LIMP = new HashMap<>();

	private LimpLimbs() {
	}

	/** One tick for {@code carried} over {@code carrier}'s shoulder; {@code sway} is the body's (back, left) from CarryClient. */
	static void step(Entity carried, LivingEntity carrier, float swayBack, float swayLeft) {
		Limp l = LIMP.computeIfAbsent(carried.getId(), id -> new Limp());
		System.arraycopy(l.angle, 0, l.angleO, 0, l.angle.length);
		double vx = carrier.getX() - carrier.xo, vz = carrier.getZ() - carrier.zo;
		if (!l.started) {
			l.started = true;
			l.vx = vx;
			l.vz = vz;
			l.yaw = carrier.yBodyRot;
			l.swayBack = swayBack;
			l.swayLeft = swayLeft;
		}
		float ax = (float)(vx - l.vx), az = (float)(vz - l.vz);
		l.vx = vx;
		l.vz = vz;
		float yaw = carrier.yBodyRot * Mth.DEG_TO_RAD;
		float ahead = ax * -Mth.sin(yaw) + az * Mth.cos(yaw);
		float right = ax * -Mth.cos(yaw) + az * -Mth.sin(yaw);
		float turn = Mth.wrapDegrees(carrier.yBodyRot - l.yaw);
		l.yaw = carrier.yBodyRot;
		// the body's own swing over the shoulder this tick: the arms and head hang from it
		float bodyBack = swayBack - l.swayBack, bodyLeft = swayLeft - l.swayLeft;
		l.swayBack = swayBack;
		l.swayLeft = swayLeft;
		float jolt = 0.0F;
		if (carrier.onGround()) {
			float phase = carrier.walkAnimation.position() * 0.6662F;
			float stride = Math.min(1.2F, carrier.walkAnimation.speed());
			jolt = Math.max(0.0F, Mth.sin(phase * 2.0F)) * STEP * stride;
		}
		for (int i = 0; i < LIMBS; i++) {
			int b = i * 2, s = b + 1;
			// a start throws them back (toward the carrier's back), a stop forward; going right swings them left; out of a turn
			float drive = ahead * SHOVE + jolt * (i % 2 == 0 ? 1.0F : 0.8F);
			float driveSide = -right * SHOVE + turn * TURN;
			if (i >= 2) {
				drive -= bodyBack * SWAY_COUPLE;
				driveSide -= bodyLeft * SWAY_COUPLE;
			}
			// gravity: back toward hanging straight down
			l.speed[b] = (l.speed[b] + drive - Mth.sin(l.angle[b]) * PULL[i]) * DAMPING[i];
			l.speed[s] = (l.speed[s] + driveSide - Mth.sin(l.angle[s]) * PULL[i]) * DAMPING[i];
			l.angle[b] += l.speed[b];
			l.angle[s] += l.speed[s];
			if (Math.abs(l.angle[b]) > REACH[i]) {
				// as far as the joint goes: it stops there
				l.angle[b] = Math.copySign(REACH[i], l.angle[b]);
				l.speed[b] *= -0.2F;
			}
			if (Math.abs(l.angle[s]) > REACH_SIDE[i]) {
				l.angle[s] = Math.copySign(REACH_SIDE[i], l.angle[s]);
				l.speed[s] *= -0.2F;
			}
		}
	}

	/** This frame's swing of {@code carried}'s limbs, {back, left} for each of {@link #LIMBS}; null if it has none yet. */
	static float @Nullable [] of(Entity carried, float partialTicks) {
		Limp l = LIMP.get(carried.getId());
		if (l == null || !l.started) {
			return null;
		}
		float[] out = new float[LIMBS * 2];
		for (int i = 0; i < out.length; i++) {
			out[i] = Mth.lerp(partialTicks, l.angleO[i], l.angle[i]);
		}
		return out;
	}

	/** Forget whoever isn't held over a shoulder any more. */
	static void keepOnly(java.util.function.IntPredicate held) {
		LIMP.keySet().removeIf(id -> !held.test(id));
	}

	static void clear() {
		LIMP.clear();
	}
}
