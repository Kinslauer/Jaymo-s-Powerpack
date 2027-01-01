package com.jaymospowers.client;

import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Both hands on a long gun, lying down: Andy (2026-12-31), "all two handed firearms should have the user take a more bladed stance so
 * both hands can touch the weapon". The arms are short, so the gun's hand is drawn back with its elbow bent, and the other reaches the
 * barrel ahead of it.
 *
 * @param right the right arm's turn (radians, x y z), {@code rightElbow} how far its elbow folds; the left's the same
 * @param gun from the straight arm's hand to the bent one's, level with the look
 */
record LongGunHold(Vector3f right, float rightElbow, Vector3f left, float leftElbow, Matrix4f gun) {
	/** From the shoulder, on the belly and on the back (pixels): the gun's hand ahead and in toward the middle; the other hand past it on the barrel. */
	private static final float[] AHEAD = {6.5F, 4.5F}, IN = {2.5F, 3.5F}, BARREL = {4.2F, 3.2F};
	/** Shoulders out from the middle, and down from the neck (pixels). */
	private static final float SHOULDER = 5.0F, SHOULDER_DOWN = 2.0F;
	/** The elbows come this far out for each pixel toward the ground. */
	private static final float ELBOW_OUT = 0.5F;

	/** Reloading, the barrel's hand works this far back from its hold, and this far either way of that (pixels). */
	private static final float RAM_BACK = 1.5F, RAM = 2.5F;
	/**
	 * Passed back to be loaded: the gun goes back along the body's side, clear of the legs, until its muzzle is this far ahead of the
	 * shoulder, this far in from it and this far toward the ground, its butt out by this much a pixel; each hand reaches this far past
	 * the other as it does, and the ramrod's hand then works this far either way of the muzzle (pixels).
	 */
	private static final float MUZZLE = 7.5F, MUZZLE_IN = 0.5F, MUZZLE_LOW = 1.5F, BUTT_OUT = 0.17F, REACH = 2.5F, ROD = 2.0F;
	/** The hand takes the gun this far behind the muzzle then. */
	private static final float HELD = 3.0F;
	/** The barrel's middle, up from the line of the arm that holds it (blocks): it's tipped over about that. */
	private static final float BORE = 3.2F / 16.0F;
	/** From the grip to the muzzle as drawn in the hand (pixels: our models' by their gunpack display's 0.55); any other is as long as the musket. */
	private static final java.util.Map<String, Float> LENGTH = java.util.Map.of("blunderbuss", 21.7F, "musketoon", 22.8F, "handgonne", 20.1F, "arquebus", 26.7F);
	private static final float MUSKET = 31.0F;

	/** How long our gun {@code name} is, grip to muzzle. */
	static float length(String name) {
		return LENGTH.getOrDefault(name, MUSKET);
	}

	/** 0 to 1 over {@code from}..{@code to} (eighths of the reload), and back to 0 over {@code down}..{@code up}. */
	private static float during(float t, float from, float to, float down, float up) {
		float in = Mth.clamp((t - from) / (to - from), 0.0F, 1.0F), out = Mth.clamp((t - down) / (up - down), 0.0F, 1.0F);
		in = in * in * (3.0F - 2.0F * in);
		return in * (1.0F - out * out * (3.0F - 2.0F * out));
	}

	/**
	 * For arms that would point along the look turned by {@code x} and {@code z}; {@code back}: how far over on the back;
	 * {@code ram}: where the barrel's hand is in its strokes as the gun is loaded (-1 to 1), or NaN; {@code passing}: how far
	 * through loading it by passing it back to the ramrod (0 to 1, the same times as the drill in your own view), or NaN;
	 * {@code length}: that gun's ({@link #length}).
	 */
	static LongGunHold of(float x, float z, boolean mainRight, float back, float ram, float passing, float length) {
		float side = mainRight ? 1.0F : -1.0F;
		Matrix3f look = new Matrix3f().rotateZ(z).rotateX(x);
		Vector3f ahead = look.transform(new Vector3f(0.0F, 1.0F, 0.0F)), in = look.transform(new Vector3f(side, 0.0F, 0.0F));
		Vector3f main = new Vector3f(-SHOULDER * side, SHOULDER_DOWN, 0.0F), other = new Vector3f(SHOULDER * side, SHOULDER_DOWN, 0.0F);
		Vector3f hand = new Vector3f(main).fma(Mth.lerp(back, AHEAD[0], AHEAD[1]), ahead).fma(Mth.lerp(back, IN[0], IN[1]), in);
		Vector3f barrel = new Vector3f(hand).fma(Mth.lerp(back, BARREL[0], BARREL[1]) + (Float.isNaN(ram) ? 0.0F : ram * RAM - RAM_BACK), ahead);
		// where the gun is held, apart from the hand once it's passed back
		Vector3f grip = new Vector3f(hand);
		Quaternionf lies = new Quaternionf().rotationZYX(z, 0.0F, x);
		// (the ground is the model's front on the belly, its back on the back)
		float ground = back < 0.5F ? -1.0F : 1.0F, tip = 0.0F;
		if (!Float.isNaN(passing)) {
			float t = passing * 8.0F, pass = during(t, 1.75F, 3.3F, 6.7F, 7.5F), rod = during(t, 4.2F, 4.5F, 6.1F, 6.4F);
			tip = during(t, 3.4F, 3.7F, 6.35F, 6.6F);
			// (hand over hand: three pulls back, two pushes out)
			float over = pass <= 0.0F || pass >= 1.0F ? 0.0F : Mth.sin(pass * 3.0F * Mth.PI) * REACH;
			// (by the muzzle, from ahead of you to beside your face, as the gun turns from the look to your own side; both hands are
			// on it wherever it is)
			Vector3f beside = new Vector3f(BUTT_OUT * side, ahead.y, 0.0F).normalize();
			Vector3f muzzle = new Vector3f(main).add(MUZZLE_IN * side, 0.0F, MUZZLE_LOW * ground).fma(MUZZLE, beside);
			muzzle = new Vector3f(hand).fma(length, ahead).lerp(muzzle, pass);
			lies.slerp(new Quaternionf().rotationTo(ahead, beside).mul(lies), pass);
			Vector3f along = lies.transform(new Vector3f(0.0F, 1.0F, 0.0F));
			grip.set(muzzle).fma(-length, along);
			float held = (length - HELD) * pass + over;
			barrel.set(grip).fma(held + Mth.lerp(back, BARREL[0], BARREL[1]) * (1.0F - 0.6F * pass) - 2.0F * over, along);
			hand.set(grip).fma(Mth.lerp(rod, held, length + ROD * Mth.sin(t * 4.0F)), along);
		}
		Arm gunArm = arm(hand.sub(main, new Vector3f()), new Vector3f(-side * ELBOW_OUT, 0.0F, ground), x, z);
		Arm helper = arm(barrel.sub(other, new Vector3f()), new Vector3f(side * ELBOW_OUT, 0.0F, ground), x, z);
		Matrix4f gun = new Matrix4f().translate(main.x / 16.0F, main.y / 16.0F, main.z / 16.0F)
			.rotate(new Quaternionf().rotationZYX(gunArm.turn.z, gunArm.turn.y, gunArm.turn.x)).invert()
			.translate(grip.x / 16.0F, grip.y / 16.0F, grip.z / 16.0F).rotate(lies)
			.translate(0.0F, 0.0F, -BORE).rotateY(Mth.PI * tip * side).translate(0.0F, 0.0F, BORE)
			.translate(0.0F, -(CrawlPose.UPPER_ARM + CrawlPose.FOREARM) / 16.0F, 0.0F);
		return mainRight ? new LongGunHold(gunArm.turn, gunArm.elbow, helper.turn, helper.elbow, gun)
			: new LongGunHold(helper.turn, helper.elbow, gunArm.turn, gunArm.elbow, gun);
	}

	private record Arm(Vector3f turn, float elbow) {
	}

	/** An arm whose hand is {@code reach} from its shoulder, its elbow out toward {@code elbow}; the turn nearest {@code x}, {@code z}, so the springs never go round the long way. */
	private static Arm arm(Vector3f reach, Vector3f elbow, float x, float z) {
		float upper = CrawlPose.UPPER_ARM, fore = CrawlPose.FOREARM;
		float r = Mth.clamp(reach.length(), fore - upper + 0.05F, upper + fore);
		Vector3f to = reach.normalize(new Vector3f());
		float fold = (float) Math.acos(Mth.clamp((r * r - upper * upper - fore * fore) / (2.0F * upper * fore), -1.0F, 1.0F));
		float off = (float) Mth.atan2(fore * Mth.sin(fold), upper + fore * Mth.cos(fold));
		Vector3f out = elbow.fma(-elbow.dot(to), to, new Vector3f()).normalize();
		// (the upper arm leans off the straight line toward the elbow, and the forearm folds back across it)
		Vector3f down = new Vector3f(to).mul(Mth.cos(off)).fma(Mth.sin(off), out), behind = new Vector3f(out).mul(Mth.cos(off)).fma(-Mth.sin(off), to);
		Vector3f turn = new Quaternionf().setFromNormalized(new Matrix3f(down.cross(behind, new Vector3f()), down, behind)).getEulerAnglesZYX(new Vector3f());
		Vector3f same = new Vector3f(turn.x + Mth.PI, Mth.PI - turn.y, turn.z + Mth.PI);
		near(turn, x, z);
		near(same, x, z);
		return new Arm(far(turn, x, z) <= far(same, x, z) ? turn : same, fold);
	}

	private static void near(Vector3f turn, float x, float z) {
		turn.set(x + wrap(turn.x - x), wrap(turn.y), z + wrap(turn.z - z));
	}

	private static float far(Vector3f turn, float x, float z) {
		return Mth.square(turn.x - x) + turn.y * turn.y + Mth.square(turn.z - z);
	}

	private static float wrap(float angle) {
		return angle - Mth.TWO_PI * Math.round(angle / Mth.TWO_PI);
	}
}
