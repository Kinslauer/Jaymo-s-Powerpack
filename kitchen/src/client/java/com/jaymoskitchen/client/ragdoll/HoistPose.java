package com.jaymoskitchen.client.ragdoll;

import com.jaymoskitchen.ragdoll.GetUp;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

/**
 * How a body hoisted up by limbs of its own ({@link GetUp.Rise#hoisted}: tendrils, Octo arms, nanite legs) is drawn, in
 * place of the plain rise {@link RisePose} draws. Andy (2026-12-16, a clip of a body caught by spider legs and lifted on
 * them, and a crouched perch on four planted legs): the limbs reach out and plant round the body where it lies, hoist it
 * off the ground (it hangs a moment, arms and legs dangling), it swings its feet under itself and lands in a low crouched
 * perch, then stands. On its back it's lifted from the back and swung upright, no roll over first. The limbs themselves are
 * Jaymo's Powers' ({@link RisePose#hoist} tells them where the body is); this is only the body.
 */
final class HoistPose {
	/** The keys (share of the rise): the limbs reaching and planting, lifting, hung, feet swung under, landed, perched, up. */
	static final float[] KEYS = {0.00F, 0.20F, 0.38F, 0.50F, 0.62F, 0.70F, 0.84F, 1.00F};
	/** How far the torso is turned up from lying on the belly (degrees; 90 upright): lifted on a tilt, upright, leaning in the perch. */
	static final float[] TORSO_BELLY = {0, 0, 35, 62, 78, 62, 64, 90};
	/** The same off the back (degrees: 180 on the back, head behind): swung up the other way. */
	static final float[] TORSO_BACK = {180, 180, 140, 112, 95, 62, 64, 90};
	/** The hips' height (blocks, for a player-sized body; 0.75 stood): lifted clear, then down into the crouch, then up. */
	static final float[] HIP = {0.13F, 0.13F, 0.62F, 0.92F, 0.80F, 0.42F, 0.45F, 0.75F};
	/** The legs (degrees; - forward): dangling, swung forward under the body, set in the crouch (spread {@link #SPREAD}), stood on. */
	static final float[] LEGS = {0, 0, 10, 15, -40, -62, -58, 0};
	/** The arms (degrees from along the body): hanging slack, then out for balance in the perch, then down. */
	static final float[] ARMS = {-10, -10, -25, -15, -30, -55, -45, 0};
	/** The head (degrees; + down): looking about as it hangs, ahead in the perch. */
	static final float[] HEAD = {-30, -30, -20, 10, 0, -25, -20, 0};
	/** How far the legs and arms spread out to the sides in the perch (radians). */
	static final float SPREAD = 0.38F, ARM_OUT = 0.35F;
	/** The body hangs and sways from the limbs between these shares, this much (degrees). */
	static final float HANG_FROM = 0.25F, HANG_TO = 0.6F, HANG_SWAY = 6.0F;
	/** It turns to its own facing over the stand (from this share), and hands the limbs back to the model over the last. */
	static final float FACE_FROM = 0.8F, HAND_FROM = 0.9F;

	private HoistPose() {
	}

	/** How far through the rise (0-1). */
	static float share(RisePose.Frame frame) {
		return Mth.clamp(frame.age() / frame.rise().ticks(), 0.0F, 1.0F);
	}

	/** The way the body faces: the way it lay (off the back, where its feet pointed), turning to its own as it stands. */
	static float yaw(RisePose.Frame frame) {
		GetUp.Rise rise = frame.rise();
		float from = rise.faceUp() ? rise.yaw() + 180.0F : rise.yaw();
		float turn = RisePose.smooth((share(frame) - FACE_FROM) / (1.0F - FACE_FROM));
		return from + Mth.wrapDegrees(frame.bodyRot() - from) * turn;
	}

	/** The body's move off the stood pose (at the feet, facing -z, y up), as {@link RisePose#body} has it. */
	static Matrix4f body(RisePose.Frame frame) {
		float t = share(frame);
		float k = frame.size();
		float torso = RisePose.curve(KEYS, frame.rise().faceUp() ? TORSO_BACK : TORSO_BELLY, t);
		float hip = RisePose.curve(KEYS, HIP, t);
		Matrix4f m = new Matrix4f();
		m.translate(0.0F, hip * k, 0.0F);
		float hang = hang(t, frame.ageInTicks());
		if (hang != 0.0F) {
			m.rotateZ(hang * Mth.DEG_TO_RAD);
		}
		m.rotateX(-(90.0F - torso) * Mth.DEG_TO_RAD);
		m.translate(0.0F, -0.75F * k, 0.0F);
		return m;
	}

	/** Swaying where it hangs from the limbs (degrees), 0 outside it. */
	private static float hang(float t, float age) {
		if (t <= HANG_FROM || t >= HANG_TO) {
			return 0.0F;
		}
		float x = (t - HANG_FROM) / (HANG_TO - HANG_FROM);
		return HANG_SWAY * Mth.sin(Mth.PI * x) * Mth.sin(age * 0.6F);
	}

	/** The limbs, after the model's own animation: dangling as it's lifted, then the perch, then stood. */
	static void apply(ModelPart root, RisePose.Frame frame) {
		float t = share(frame);
		float mine = 1.0F - RisePose.smooth((t - HAND_FROM) / (1.0F - HAND_FROM));
		if (mine <= 0.0F) {
			return;
		}
		boolean back = frame.rise().faceUp();
		float torso = RisePose.curve(KEYS, back ? TORSO_BACK : TORSO_BELLY, t);
		// while lifted the arms and legs hang toward the ground, whichever way up the body is
		float dangle = 1.0F - RisePose.smooth((t - 0.45F) / 0.2F);
		float down = -(90.0F - torso);
		float legs = RisePose.curve(KEYS, LEGS, t);
		float arms = RisePose.curve(KEYS, ARMS, t);
		float head = RisePose.curve(KEYS, HEAD, t);
		float lying = 1.0F - RisePose.smooth(t / 0.3F);
		float legX = Mth.lerp(dangle, legs, down * 0.8F);
		float armX = Mth.lerp(dangle, arms, down * 0.9F);
		// lying, the limbs as they were: flat along the body
		legX = Mth.lerp(lying, legX, 0.0F);
		armX = Mth.lerp(lying, armX, back ? 0.0F : -10.0F);
		float perch = RisePose.smooth((t - 0.5F) / 0.15F) * (1.0F - RisePose.smooth((t - 0.86F) / 0.14F));
		float swing = dangle * (1.0F - lying) * 0.12F * Mth.sin(frame.ageInTicks() * 0.6F);
		RisePose.set(root, "body", 0.0F, 0.0F, 0.0F, mine);
		RisePose.set(root, "right_arm", RisePose.deg(armX) + swing, 0.0F, ARM_OUT * perch + 0.1F, mine);
		RisePose.set(root, "left_arm", RisePose.deg(armX) - swing, 0.0F, -ARM_OUT * perch - 0.1F, mine);
		RisePose.set(root, "right_leg", RisePose.deg(legX) - swing, 0.0F, SPREAD * perch + 0.05F, mine);
		RisePose.set(root, "left_leg", RisePose.deg(legX) + swing, 0.0F, -SPREAD * perch - 0.05F, mine);
		RisePose.set(root, "head", RisePose.deg(head), 0.0F, 0.0F, mine);
	}
}
