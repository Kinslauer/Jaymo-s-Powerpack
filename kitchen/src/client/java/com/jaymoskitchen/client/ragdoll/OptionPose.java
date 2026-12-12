package com.jaymoskitchen.client.ragdoll;

import com.jaymoskitchen.ragdoll.GetUp;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

/**
 * How a player's ground options ({@link GetUp#choose}) are drawn, in place of the plain rise {@link RisePose} draws: the
 * same whole-body move (the body laid out from the hips, after the renderer's turn) and the same limbs, so first person
 * ({@link RisePose#eye}) and everyone else's view follow it as they do the plain rise.
 * <ul>
 * <li>the roll to the feet: turned side on to where it goes, a log roll along the ground (the client moves the player with
 * it, {@code LimpController}), then up off the belly at once, the plain rise's last part;</li>
 * <li>up behind the guard: the plain rise, quicker, turning to face the way, the arms up in a guard once off the hands;</li>
 * <li>the low kick: up onto one knee, the front leg sweeping out low, then up;</li>
 * <li>the middle kick: up onto one knee, stood, then a front kick leaning back;</li>
 * <li>the spring kick: on the back, the legs drawn up over the chest and the hands by the head, then a kip up onto the
 * feet, kicking out as it goes.</li>
 * </ul>
 * The guard and the knee kicks turn over onto the belly first if it lies on its back, the spring kick onto its back.
 */
final class OptionPose {
	/** The spring kick: the keys (share of it), the torso (degrees: 180 on the back, head behind; 90 stood), the hips' height. */
	static final float[] SPRING_KEYS = {0.00F, 0.25F, 0.45F, 0.60F, 0.80F, 1.00F};
	static final float[] SPRING_TORSO = {180, 175, 150, 105, 92, 90};
	static final float[] SPRING_HIP = {0.13F, 0.16F, 0.45F, 0.85F, 0.80F, 0.75F};
	/** Its legs (degrees; - forward, over the chest lying on the back), arms (- overhead: the hands by the head), head (+ tucked). */
	static final float[] SPRING_LEGS = {0, -150, -40, -75, -10, 0};
	static final float[] SPRING_ARMS = {0, -170, -60, -30, -10, 0};
	static final float[] SPRING_HEAD = {0, 30, 10, 0, 0, 0};
	/** The roll: the hips' height lying flat, and how much higher on its side (blocks); the arms stretched overhead. */
	static final float ROLL_HIP = 0.13F, ROLL_SIDE = 0.14F, ROLL_ARMS = -165.0F;
	/** The roll's turn side on, as a share of the log roll. */
	static final float ROLL_TURN = 0.3F;
	/** Where the roll's rise off the belly starts in the plain rise (its share). */
	static final float ROLL_UP_FROM = 0.08F;
	/** The knee kicks are on one knee at this share of the plain rise. */
	static final float KNEE = 0.6F;
	/** The guard: the arms come up from this share of the rise, all the way by this much more; held forward, turned in. */
	static final float GUARD_FROM = 0.42F, GUARD_IN = 0.2F, GUARD_ARM = -95.0F, GUARD_TURN = 30.0F;
	/** The low kick's leg out (degrees; - forward), and the lean back as it kicks. */
	static final float LOW_LEG = -105.0F, LOW_LEAN = 12.0F;
	/** The middle kick's leg up (degrees), the lean back (degrees past upright). */
	static final float MID_LEG = -95.0F, MID_LEAN = 10.0F;
	/** Every option turns to the body's own facing over this last share of it, and hands the limbs back over this one. */
	static final float FACE_FROM = 0.88F, HAND_FROM = 0.85F;

	/** One frame of an option: the way the body faces, how it lies, and the limbs (degrees), and how much of them is ours. */
	private static final class Pose {
		float yaw, torso, hipY = ROLL_HIP, hipZ, flip;
		float rArm, lArm, out, rArmY, lArmY, rLeg, lLeg, rLegZ = 0.05F, lLegZ = -0.05F, head;
		float mine = 1.0F;

		/** The plain rise's pose at share {@code t} (no sway: the options find their balance at once). */
		Pose plain(float t) {
			this.torso = RisePose.curve(RisePose.KEYS, RisePose.TORSO, t);
			this.hipY = RisePose.curve(RisePose.KEYS, RisePose.HIP_HEIGHT, t);
			this.hipZ = RisePose.curve(RisePose.KEYS, RisePose.HIP_BACK, t);
			this.rArm = RisePose.curve(RisePose.KEYS, RisePose.RIGHT_ARM, t);
			this.lArm = RisePose.curve(RisePose.KEYS, RisePose.LEFT_ARM, t);
			this.out = RisePose.curve(RisePose.KEYS, RisePose.ARM_OUT, t);
			this.rLeg = RisePose.curve(RisePose.KEYS, RisePose.RIGHT_LEG, t);
			this.lLeg = RisePose.curve(RisePose.KEYS, RisePose.LEFT_LEG, t);
			this.head = RisePose.curve(RisePose.KEYS, RisePose.HEAD, t);
			this.flip = 0.0F;
			return this;
		}
	}

	private OptionPose() {
	}

	static float yaw(RisePose.Frame frame) {
		return pose(frame).yaw;
	}

	/** The body's move off the stood pose (at the feet, facing -z, y up), as {@link RisePose#body} has it. */
	static Matrix4f body(RisePose.Frame frame) {
		Pose p = pose(frame);
		float k = frame.size();
		Matrix4f m = new Matrix4f();
		m.translate(0.0F, p.hipY * k, p.hipZ * k);
		m.rotateX(-(90.0F - p.torso) * Mth.DEG_TO_RAD);
		if (p.flip != 0.0F) {
			m.rotateY(p.flip * Mth.DEG_TO_RAD);
		}
		m.translate(0.0F, -0.75F * k, 0.0F);
		return m;
	}

	/** The limbs, after the model's own animation. */
	static void apply(ModelPart root, RisePose.Frame frame) {
		Pose p = pose(frame);
		if (p.mine <= 0.0F) {
			return;
		}
		RisePose.set(root, "body", 0.0F, 0.0F, 0.0F, p.mine);
		RisePose.set(root, "right_arm", RisePose.deg(p.rArm), RisePose.deg(p.rArmY), RisePose.deg(p.out), p.mine);
		RisePose.set(root, "left_arm", RisePose.deg(p.lArm), RisePose.deg(p.lArmY), -RisePose.deg(p.out), p.mine);
		RisePose.set(root, "right_leg", RisePose.deg(p.rLeg), 0.0F, p.rLegZ, p.mine);
		RisePose.set(root, "left_leg", RisePose.deg(p.lLeg), 0.0F, p.lLegZ, p.mine);
		RisePose.set(root, "head", RisePose.deg(p.head), 0.0F, 0.0F, p.mine);
	}

	// ===== each option ====================================================================================================

	private static Pose pose(RisePose.Frame frame) {
		GetUp.Rise rise = frame.rise();
		float age = frame.age();
		Pose p = new Pose();
		p.yaw = rise.yaw();
		int turn = rise.turnTicks();
		if (age < turn) {
			turnOver(p, age / turn, rise.option() == GetUp.SPRING);
		} else {
			float a = age - turn;
			switch (rise.option()) {
				case GetUp.ROLL -> roll(p, rise, frame, age);
				case GetUp.GUARD -> guard(p, rise, a / GetUp.GUARD_TICKS);
				case GetUp.LOW -> low(p, rise, a);
				case GetUp.MID -> mid(p, rise, a);
				default -> spring(p, rise, a / GetUp.SPRING_TICKS);
			}
		}
		// turning to the body's own facing as it ends, so it doesn't snap round once it's up
		float share = age / rise.ticks();
		p.yaw = blend(p.yaw, frame.bodyRot(), RisePose.smooth((share - FACE_FROM) / (1.0F - FACE_FROM)));
		p.mine = Math.min(p.mine, 1.0F - RisePose.smooth((share - HAND_FROM) / (1.0F - HAND_FROM)));
		return p;
	}

	/** The quick turn over first: off the back onto the belly, or ({@code ontoBack}, the spring kick) off the belly onto the back. */
	private static void turnOver(Pose p, float r, boolean ontoBack) {
		float s = RisePose.smooth(r);
		p.torso = 0.0F;
		p.flip = 180.0F * (ontoBack ? s : 1.0F - s);
		p.hipY = ROLL_HIP + RisePose.ROLL_LIFT * Mth.sin(Mth.PI * s);
		float reach = ontoBack ? 1.0F - s : s;
		// the arms from at its sides to planted ahead (or back), the near knee drawn up to push it over
		p.rArm = Mth.lerp(reach, -5.0F, -165.0F);
		p.lArm = Mth.lerp(reach, -5.0F, -165.0F);
		p.out = 15.0F + 50.0F * Mth.sin(Mth.PI * s);
		p.lLeg = -40.0F * Mth.sin(Mth.PI * s);
	}

	/** The roll to the feet: side on to the way, a log roll along it, then up off the belly. */
	private static void roll(Pose p, GetUp.Rise rise, RisePose.Frame frame, float age) {
		// lying along whichever side-on facing is nearer its own, rolling to its right (+) or left (-)
		float right = rise.way() - 90.0F, left = rise.way() + 90.0F;
		boolean toRight = Math.abs(Mth.wrapDegrees(right - rise.yaw())) <= Math.abs(Mth.wrapDegrees(left - rise.yaw()));
		float along = toRight ? right : left;
		float side = toRight ? 1.0F : -1.0F;
		if (age < GetUp.ROLL_LOG_TICKS) {
			float r = age / GetUp.ROLL_LOG_TICKS;
			// from the belly one whole turn, from the back one and a half: over onto the belly either way
			float from = rise.faceUp() ? 180.0F : 0.0F;
			float turns = rise.faceUp() ? 540.0F : 360.0F;
			p.flip = from + side * turns * r;
			p.yaw = blend(rise.yaw(), along, RisePose.smooth(r / ROLL_TURN));
			p.torso = 0.0F;
			p.hipY = ROLL_HIP + ROLL_SIDE * Math.abs(Mth.sin(p.flip * Mth.DEG_TO_RAD));
			p.rArm = ROLL_ARMS;
			p.lArm = ROLL_ARMS;
			p.out = 5.0F;
			p.rLeg = 0.0F;
			p.lLeg = 0.0F;
			p.head = -10.0F;
			return;
		}
		float u = (age - GetUp.ROLL_LOG_TICKS) / GetUp.ROLL_UP_TICKS;
		float t = ROLL_UP_FROM + (1.0F - ROLL_UP_FROM) * u;
		p.plain(t);
		p.yaw = blend(along, frame.bodyRot(), RisePose.smooth((t - RisePose.TURN_FROM) / (1.0F - RisePose.TURN_FROM)));
	}

	/** Up behind the guard: the plain rise, facing the way, the arms up in front once they're off the ground. */
	private static void guard(Pose p, GetUp.Rise rise, float g) {
		p.plain(g);
		p.yaw = blend(rise.yaw(), rise.way(), RisePose.smooth(g / 0.4F));
		float up = RisePose.smooth((g - GUARD_FROM) / GUARD_IN);
		p.rArm = Mth.lerp(up, p.rArm, GUARD_ARM);
		p.lArm = Mth.lerp(up, p.lArm, GUARD_ARM);
		p.rArmY = -GUARD_TURN * up;
		p.lArmY = GUARD_TURN * up;
		p.out = Mth.lerp(up, p.out, 0.0F);
	}

	/** Up onto one knee (both knee kicks), facing the way as it goes. */
	private static void knee(Pose p, GetUp.Rise rise, float a) {
		float x = a / GetUp.KNEE_TICKS;
		p.plain(KNEE * x);
		p.yaw = blend(rise.yaw(), rise.way(), RisePose.smooth(x));
	}

	/** The low kick: on one knee, the front leg swept out low at the shins, then up. */
	private static void low(Pose p, GetUp.Rise rise, float a) {
		if (a < GetUp.KNEE_TICKS) {
			knee(p, rise, a);
			return;
		}
		p.yaw = rise.way();
		a -= GetUp.KNEE_TICKS;
		if (a < GetUp.LOW_KICK_TICKS) {
			p.plain(KNEE);
			float b = bell(a / GetUp.LOW_KICK_TICKS, (float) GetUp.LOW_LANDS / GetUp.LOW_KICK_TICKS);
			p.rLeg = Mth.lerp(b, p.rLeg, LOW_LEG);
			p.rLegZ = 0.05F + 0.25F * b;
			p.torso -= LOW_LEAN * b;
			// a hand down for balance
			p.lArm = Mth.lerp(b, p.lArm, -60.0F);
			return;
		}
		float u = (a - GetUp.LOW_KICK_TICKS) / GetUp.LOW_UP_TICKS;
		p.plain(KNEE + (1.0F - KNEE) * u);
	}

	/** The middle kick: on one knee, stood, then a front kick leaning back. */
	private static void mid(Pose p, GetUp.Rise rise, float a) {
		if (a < GetUp.KNEE_TICKS) {
			knee(p, rise, a);
			return;
		}
		p.yaw = rise.way();
		a -= GetUp.KNEE_TICKS;
		if (a < GetUp.MID_STAND_TICKS) {
			p.plain(KNEE + (1.0F - KNEE) * a / GetUp.MID_STAND_TICKS);
			return;
		}
		p.plain(1.0F);
		float b = bell((a - GetUp.MID_STAND_TICKS) / GetUp.MID_KICK_TICKS, (float) GetUp.MID_LANDS / GetUp.MID_KICK_TICKS);
		p.rLeg = MID_LEG * b;
		p.lLeg = 5.0F * b;
		p.torso = 90.0F + MID_LEAN * b;
		p.rArm = 20.0F * b;
		p.lArm = -35.0F * b;
		p.head = 10.0F * b;
	}

	/** The spring kick: on the back, legs drawn up over the chest, then the kip up onto the feet, kicking out. */
	private static void spring(Pose p, GetUp.Rise rise, float u) {
		// lying on the back with the head behind: facing where the feet point, the opposite of where the head lies
		p.yaw = blend(rise.yaw() + 180.0F, rise.way(), RisePose.smooth((u - 0.3F) / 0.4F));
		p.torso = RisePose.curve(SPRING_KEYS, SPRING_TORSO, u);
		p.hipY = RisePose.curve(SPRING_KEYS, SPRING_HIP, u);
		float legs = RisePose.curve(SPRING_KEYS, SPRING_LEGS, u);
		p.rLeg = legs;
		p.lLeg = legs * 0.9F;
		float arms = RisePose.curve(SPRING_KEYS, SPRING_ARMS, u);
		p.rArm = arms;
		p.lArm = arms;
		p.out = 10.0F;
		p.head = RisePose.curve(SPRING_KEYS, SPRING_HEAD, u);
	}

	// ===== helpers ========================================================================================================

	/** Up to 1 at {@code peak} (share of the move) and back down to 0 by its end. */
	private static float bell(float s, float peak) {
		if (s < peak) {
			return RisePose.smooth(s / peak);
		}
		return 1.0F - RisePose.smooth((s - peak) / (1.0F - peak));
	}

	/** A yaw {@code x} of the way from {@code from} to {@code to}, the short way round. */
	private static float blend(float from, float to, float x) {
		return from + Mth.wrapDegrees(to - from) * x;
	}
}
