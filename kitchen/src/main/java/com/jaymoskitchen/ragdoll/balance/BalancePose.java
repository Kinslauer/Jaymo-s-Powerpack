package com.jaymoskitchen.ragdoll.balance;

/**
 * How a balancing body is to be drawn at one instant, in the frame a {@code HumanoidModel} uses.
 *
 * <h2>The frame</h2>
 * Everything is in the model's own space, exactly as a {@code ModelPart} takes it: pixels, +x to the body's left, +y
 * <b>down</b>, +z to its <b>back</b>, the soles at y = 24. The space stands where the entity is drawn (its interpolated
 * position) and is turned by its interpolated body yaw, as {@code LivingEntityRenderer} sets it up before the model is
 * drawn. Nothing else may tip or turn the body at the same time (a stagger pose's {@code PoseStack} turns, a crouch).
 *
 * <h2>Using it</h2>
 * For each part, in the vanilla layout where all six hang straight from the root:
 * <pre>
 * part.x = restX + pose.x[PART];   part.y = restY + pose.y[PART];   part.z = restZ + pose.z[PART];
 * part.xRot = pose.xRot[PART];     part.yRot = pose.yRot[PART];     part.zRot = pose.zRot[PART];
 * </pre>
 * where rest is the part's own {@code PartPose} (vanilla: body and head 0,0,0; arms -5,2,0 and 5,2,0; legs -1.9,12,0 and
 * 1.9,12,0). The rotations are whole ones, not added to anything: they are made z first, then y, then x, as
 * {@code ModelPart.translateAndRotate} makes them. Hats, sleeves, trousers and jackets follow their part as always.
 * <p>
 * <b>Hip to the game:</b> the trunk turns about the hips, which are at the bottom of the body part, so {@link #BODY}'s
 * pivot (the neck) moves. Head and arms are already moved with it. Never hang them on the body part as well.
 *
 * <h2>Knees and elbows</h2>
 * {@link #bend} is how far each limb's lower half is turned about its own x axis against its upper half, in radians, with
 * the sign {@code KneeBend.bend} and {@code RagdollBody.bends} use: plus carries the hanging half to the back. So a knee
 * is 0 or more and an elbow 0 or less. The joint is half way down the limb's box, in the middle of its depth: 6 pixels
 * below the pivot for a leg, 4 for an arm ({@code KneeBend.bend(leg, pose.bend[R_KNEE], 6, false)},
 * {@code KneeBend.bend(arm, pose.bend[R_ELBOW], 4, false)}). Planted soles are only where they should be if the knees
 * are drawn bent about exactly that point.
 *
 * <h2>Rest</h2>
 * A body at rest gives zero in every field, to the last bit: the vanilla standing pose.
 */
public final class BalancePose {
	/** The parts, as indices into {@link #x} to {@link #zRot}. Right and left are the body's own. */
	public static final int BODY = 0, HEAD = 1, R_ARM = 2, L_ARM = 3, R_LEG = 4, L_LEG = 5, PARTS = 6;
	/** Indices into {@link #bend}, in {@code RagdollBody.bends}' order. */
	public static final int R_ELBOW = 0, L_ELBOW = 1, R_KNEE = 2, L_KNEE = 3;

	/** How far each part's pivot is from where vanilla has it, pixels. */
	public final float[] x = new float[PARTS], y = new float[PARTS], z = new float[PARTS];
	/** Each part's rotation, radians. */
	public final float[] xRot = new float[PARTS], yRot = new float[PARTS], zRot = new float[PARTS];
	/** Each elbow's and knee's bend, radians. */
	public final float[] bend = new float[4];
	/**
	 * Where the model stands and the way it faces (blocks; degrees, as Minecraft's body yaw) at this instant. A followed
	 * body's is just the position it was given, interpolated; a free body's is the place to draw it at.
	 */
	public double rootX, rootY, rootZ;
	public float yaw;

	private final double[] q = new double[12];

	/** The vanilla standing pose. The root is left as it is. */
	public void rest() {
		for (int i = 0; i < PARTS; i++) {
			x[i] = y[i] = z[i] = xRot[i] = yRot[i] = zRot[i] = 0.0F;
		}
		for (int i = 0; i < 4; i++) {
			bend[i] = 0.0F;
		}
	}

	public boolean isRest() {
		for (int i = 0; i < PARTS; i++) {
			if (x[i] != 0.0F || y[i] != 0.0F || z[i] != 0.0F || xRot[i] != 0.0F || yRot[i] != 0.0F || zRot[i] != 0.0F) {
				return false;
			}
		}
		return bend[0] == 0.0F && bend[1] == 0.0F && bend[2] == 0.0F && bend[3] == 0.0F;
	}

	/**
	 * Makes this pose the one {@code share} of the way from {@code from} (0) to {@code to} (1), turning each part the short
	 * way round. For taking over from, and giving back to, whatever pose the game had: fill one with the parts as the
	 * game's own animation left them (less their rest places), and mix over two or three ticks. The root is {@code to}'s.
	 * Feet only hold their ground at a share of 1. Either may be this pose.
	 */
	public void mix(BalancePose from, BalancePose to, float share) {
		float keep = 1.0F - share;
		for (int i = 0; i < PARTS; i++) {
			euler(from.xRot[i], from.yRot[i], from.zRot[i], q, 0);
			euler(to.xRot[i], to.yRot[i], to.zRot[i], q, 4);
			Quat.lerp(q, 0, q, 4, share, q, 8);
			x[i] = from.x[i] * keep + to.x[i] * share;
			y[i] = from.y[i] * keep + to.y[i] * share;
			z[i] = from.z[i] * keep + to.z[i] * share;
			turn(i, q[8], q[9], q[10], q[11]);
		}
		for (int i = 0; i < 4; i++) {
			bend[i] = from.bend[i] * keep + to.bend[i] * share;
		}
		rootX = to.rootX;
		rootY = to.rootY;
		rootZ = to.rootZ;
		yaw = to.yaw;
	}

	/** Copies {@code from} into this pose. */
	public void set(BalancePose from) {
		for (int i = 0; i < PARTS; i++) {
			x[i] = from.x[i];
			y[i] = from.y[i];
			z[i] = from.z[i];
			xRot[i] = from.xRot[i];
			yRot[i] = from.yRot[i];
			zRot[i] = from.zRot[i];
		}
		System.arraycopy(from.bend, 0, bend, 0, 4);
		rootX = from.rootX;
		rootY = from.rootY;
		rootZ = from.rootZ;
		yaw = from.yaw;
	}

	/** The turn a model part's three angles make (z first, then y, then x). */
	private static void euler(double xr, double yr, double zr, double[] out, int o) {
		double cx = StrictMath.cos(xr * 0.5), sx = StrictMath.sin(xr * 0.5), cy = StrictMath.cos(yr * 0.5), sy = StrictMath.sin(yr * 0.5),
			cz = StrictMath.cos(zr * 0.5), sz = StrictMath.sin(zr * 0.5);
		out[o] = sx * cy * cz - cx * sy * sz;
		out[o + 1] = cx * sy * cz + sx * cy * sz;
		out[o + 2] = cx * cy * sz - sx * sy * cz;
		out[o + 3] = cx * cy * cz + sx * sy * sz;
	}

	/** Sets part {@code i}'s angles from a turn in the model's frame. */
	void turn(int i, double qx, double qy, double qz, double qw) {
		double r20 = 2.0 * (qx * qz - qy * qw);
		yRot[i] = (float) -StrictMath.asin(Math.max(-1.0, Math.min(1.0, r20)));
		xRot[i] = (float) StrictMath.atan2(2.0 * (qy * qz + qx * qw), 1.0 - 2.0 * (qx * qx + qy * qy));
		zRot[i] = (float) StrictMath.atan2(2.0 * (qx * qy + qz * qw), 1.0 - 2.0 * (qy * qy + qz * qz));
	}
}
