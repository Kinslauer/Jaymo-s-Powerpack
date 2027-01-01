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
	 * For arms that would point along the look turned by {@code x} and {@code z}; {@code back}: how far over on the back;
	 * {@code ram}: where the barrel's hand is in its strokes as the gun is loaded (-1 to 1), or NaN.
	 */
	static LongGunHold of(float x, float z, boolean mainRight, float back, float ram) {
		float side = mainRight ? 1.0F : -1.0F;
		Matrix3f look = new Matrix3f().rotateZ(z).rotateX(x);
		Vector3f ahead = look.transform(new Vector3f(0.0F, 1.0F, 0.0F)), in = look.transform(new Vector3f(side, 0.0F, 0.0F));
		Vector3f main = new Vector3f(-SHOULDER * side, SHOULDER_DOWN, 0.0F), other = new Vector3f(SHOULDER * side, SHOULDER_DOWN, 0.0F);
		Vector3f hand = new Vector3f(main).fma(Mth.lerp(back, AHEAD[0], AHEAD[1]), ahead).fma(Mth.lerp(back, IN[0], IN[1]), in);
		Vector3f barrel = new Vector3f(hand).fma(Mth.lerp(back, BARREL[0], BARREL[1]) + (Float.isNaN(ram) ? 0.0F : ram * RAM - RAM_BACK), ahead);
		// (the ground is the model's front on the belly, its back on the back)
		float ground = back < 0.5F ? -1.0F : 1.0F;
		Arm gunArm = arm(hand.sub(main, new Vector3f()), new Vector3f(-side * ELBOW_OUT, 0.0F, ground), x, z);
		Arm helper = arm(barrel.sub(other, new Vector3f()), new Vector3f(side * ELBOW_OUT, 0.0F, ground), x, z);
		Matrix4f gun = new Matrix4f().translate(main.x / 16.0F, main.y / 16.0F, main.z / 16.0F)
			.rotate(new Quaternionf().rotationZYX(gunArm.turn.z, gunArm.turn.y, gunArm.turn.x)).invert()
			.translate(hand.x / 16.0F, hand.y / 16.0F, hand.z / 16.0F).rotate(new Quaternionf().rotationZYX(z, 0.0F, x))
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
