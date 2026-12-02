package com.jaymoskingdoms.client.storm;

import com.jaymoskingdoms.storm.StormElementalEntity;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * The Storm Elemental's pose for one frame, drawn from code, not a model: a hovering figure (head, chest and broad
 * shoulders, two arms, and a spinning funnel that narrows to a tip), its head turning to where it looks (at most 60
 * degrees from its body), leaning into its pace with its arms and funnel trailing, and reaching forward as it casts.
 * Shared by its puffs and its core, eyes and arcs ({@link StormElementalRenderer}), so they always sit on the body.
 * Points are in its own frame (x to its right, y up from the ground, z forward, about 1.8 tall) and come out as offsets
 * from the entity in world axes. Ported from Stormcaller's ElementalPose (MIT, Drehverschluss).
 */
final class StormElementalPose {
	/** The body's points the arcs inside it reach between. */
	enum Anchor {
		CORE, HEAD, HAND_LEFT, HAND_RIGHT, SHOULDER_LEFT, SHOULDER_RIGHT, TIP
	}

	static final double HOVER = 0.2;
	static final Vec3 CORE = new Vec3(0.0, 1.15, 0.05), HEAD_CENTER = new Vec3(0.0, 1.55, 0.0);
	/** The head turns round its neck, the body leans round its hips. */
	private static final Vec3 NECK = new Vec3(0.0, 1.40, 0.0);
	private static final double LEAN_PIVOT = 0.9, MAX_HEAD_YAW = Math.toRadians(60.0);
	/** The funnel: its top and bottom, its radius at each, and its spin (radians a tick). */
	static final double VORTEX_TOP = 0.98, VORTEX_BOTTOM = 0.22, VORTEX_TOP_RADIUS = 0.24, VORTEX_BOTTOM_RADIUS = 0.025, VORTEX_SPIN = 0.12;
	private static final int APPEAR_TICKS = 20, VANISH_TICKS = 20;

	/** Age in ticks with the partial tick. */
	final float age;
	/** 0 arms down, 1 reaching forward (casting); 0..1 the core's flare after a release. */
	final float cast, coreBoost;
	/** 0 while it forms, 1 when whole; 0, rising to 1 as it drifts apart (going, or dying); 0..1 just after a hurt. */
	final float appear, vanish, hurt;
	/** Its movement over the last tick (world): the trailing parts lag behind it. */
	final Vec3 velocity;
	private final double sinYaw, cosYaw, headYaw, headPitch, lean, hover, scale;

	StormElementalPose(StormElementalEntity e, float partialTick) {
		this.age = e.tickCount + partialTick;
		float bodyYaw = Mth.rotLerp(partialTick, e.yBodyRotO, e.yBodyRot);
		float headYawAbs = Mth.rotLerp(partialTick, e.yHeadRotO, e.yHeadRot);
		double yaw = Math.toRadians(bodyYaw);
		this.sinYaw = Math.sin(yaw);
		this.cosYaw = Math.cos(yaw);
		this.headYaw = Mth.clamp(Math.toRadians(Mth.wrapDegrees(headYawAbs - bodyYaw)), -MAX_HEAD_YAW, MAX_HEAD_YAW);
		this.headPitch = Math.toRadians(Mth.clamp(e.getViewXRot(partialTick), -40.0F, 40.0F)) * 0.6;
		this.velocity = new Vec3(e.getX() - e.xo, e.getY() - e.yo, e.getZ() - e.zo);
		this.lean = Mth.clamp(Math.sqrt(this.velocity.x * this.velocity.x + this.velocity.z * this.velocity.z) * 1.6, 0.0, 0.35);
		this.hover = HOVER + 0.07 * Math.sin(this.age * 0.1);
		this.scale = e.getScale();
		this.cast = Mth.lerp(partialTick, e.clientCastPrev, e.clientCast);
		this.coreBoost = Mth.lerp(partialTick, e.clientCoreBoostPrev, e.clientCoreBoost);
		this.appear = e.isSpawning() ? Mth.clamp(this.age / APPEAR_TICKS, 0.0F, 1.0F) : 1.0F;
		float despawn = e.clientDespawnStart >= 0 ? (e.tickCount - e.clientDespawnStart + partialTick) / VANISH_TICKS : 0.0F;
		float death = e.deathTime > 0 ? (e.deathTime + partialTick) / VANISH_TICKS : 0.0F;
		this.vanish = Mth.clamp(Math.max(despawn, death), 0.0F, 1.0F);
		this.hurt = e.hurtTime > 0 ? Mth.clamp((e.hurtTime - partialTick) / 10.0F, 0.0F, 1.0F) : 0.0F;
	}

	/** A point of its own frame as an offset from the entity: {@code head} turns with its look, {@code trail} (0..1) lags its pace. */
	Vec3 offset(double x, double y, double z, boolean head, double trail) {
		if (head) {
			double dx = x - NECK.x, dy = y - NECK.y, dz = z - NECK.z;
			// pitch round x (positive looks down), then yaw round y
			double cp = Math.cos(this.headPitch), sp = Math.sin(this.headPitch);
			double y1 = dy * cp - dz * sp, z1 = dy * sp + dz * cp;
			double cy = Math.cos(this.headYaw), sy = Math.sin(this.headYaw);
			x = NECK.x + dx * cy + z1 * sy;
			y = NECK.y + y1;
			z = NECK.z - dx * sy + z1 * cy;
		}
		// lean forward round the hips
		double ly = y - LEAN_PIVOT, cl = Math.cos(this.lean), sl = Math.sin(this.lean);
		double y3 = LEAN_PIVOT + ly * cl - z * sl + this.hover, z3 = ly * sl + z * cl;
		x *= this.scale;
		y3 *= this.scale;
		z3 *= this.scale;
		// its yaw: forward is (-sin, 0, cos), right is (-cos, 0, -sin)
		Vec3 out = new Vec3(x * -this.cosYaw + z3 * -this.sinYaw, y3, x * -this.sinYaw + z3 * this.cosYaw);
		return trail > 0.0 ? out.subtract(this.velocity.x * 1.6 * trail, 0.0, this.velocity.z * 1.6 * trail) : out;
	}

	Vec3 offset(Vec3 local, boolean head, double trail) {
		return offset(local.x, local.y, local.z, head, trail);
	}

	/** A point along an arm, {@code t} 0 at the shoulder and 1 at the hand. */
	Vec3 armLocal(boolean left, double t) {
		double side = left ? -1.0 : 1.0, phase = left ? 1.7 : 0.0;
		Vec3 shoulder = new Vec3(side * 0.34, 1.30, 0.0);
		Vec3 idle = new Vec3(side * 0.50, 0.84 + 0.03 * Math.sin(this.age * 0.1 + phase), 0.06 + 0.04 * Math.sin(this.age * 0.08 + phase));
		Vec3 hand = idle.lerp(new Vec3(side * 0.20, 1.24, 0.64), this.cast);
		// bowed out a little
		return shoulder.lerp(hand, t).add(side * 0.06 * Math.sin(Math.PI * t), 0.0, 0.0);
	}

	/** A point of the funnel, {@code t} 0 at the hips and 1 at the tip, on its spinning spiral. */
	Vec3 vortexLocal(double t, double phase) {
		double y = Mth.lerp(t, VORTEX_TOP, VORTEX_BOTTOM), r = Mth.lerp(t, VORTEX_TOP_RADIUS, VORTEX_BOTTOM_RADIUS);
		double angle = phase + t * Math.PI * 4.0 + this.age * VORTEX_SPIN;
		return new Vec3(Math.cos(angle) * r, y, Math.sin(angle) * r);
	}

	Vec3 anchor(Anchor anchor) {
		return switch (anchor) {
			case CORE -> offset(CORE, false, 0.0);
			case HEAD -> offset(HEAD_CENTER, true, 0.0);
			case HAND_LEFT -> offset(armLocal(true, 1.0), false, 1.0);
			case HAND_RIGHT -> offset(armLocal(false, 1.0), false, 1.0);
			case SHOULDER_LEFT -> offset(armLocal(true, 0.0), false, 0.0);
			case SHOULDER_RIGHT -> offset(armLocal(false, 0.0), false, 0.0);
			case TIP -> offset(vortexLocal(1.0, 0.0), false, 1.0);
		};
	}

	/** The two eye slits at the front of the head: each one's left end and right end. */
	Vec3[] eyes() {
		double[] xs = {-0.105, -0.035, 0.035, 0.105};
		Vec3[] eyes = new Vec3[4];
		for (int i = 0; i < 4; i++) {
			eyes[i] = offset(new Vec3(xs[i], 1.58, 0.19), true, 0.0);
		}
		return eyes;
	}

	/** The head's up (a unit vector, turning with its pitch and lean): the slits' width lies along it. */
	Vec3 eyeUp() {
		Vec3 up = offset(0.0, 1.78, 0.19, true, 0.0).subtract(offset(0.0, 1.58, 0.19, true, 0.0));
		return up.lengthSqr() < 1.0E-8 ? new Vec3(0.0, 1.0, 0.0) : up.normalize();
	}
}
