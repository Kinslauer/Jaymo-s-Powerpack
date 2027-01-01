package com.jaymoskitchen.ragdoll.balance;

import com.jaymoskitchen.ragdoll.MeasuredRig;
import com.jaymoskitchen.ragdoll.RagdollRig;

/**
 * The true proportions of a body on four legs, which everything that balances it follows from. They come from its model
 * ({@link MeasuredRig}) and are never guessed: a body nobody measured, or one that doesn't stand on its legs (a turtle's lie
 * flat), has none, and is left as the game draws it.
 * <p>
 * Lengths are blocks, in body space: feet on y = 0, +x to its left, +z to its front. Legs are in the order
 * {@link #FR}, {@link #FL}, {@link #BR}, {@link #BL}.
 */
public final class BeastBuild {
	public static final int FR = 0, FL = 1, BR = 2, BL = 3;
	/** Legs shorter than this (blocks) don't step. */
	private static final double SHORTEST = 0.15;
	/** A person's leg, blocks: what the sizes of steps and falls are told against. */
	private static final double PERSON = 0.703;

	/** Each leg's joint, half its thickness, and its length from joint to sole. */
	final double[] x = new double[4], y = new double[4], z = new double[4], halfX = new double[4], halfZ = new double[4], length = new double[4];
	/** The point the trunk turns about: level with the hips, half way between the two pairs. */
	final double midY, midZ;
	/** From the hind legs to the front ones, and from the right ones to the left. */
	final double spine, across;
	/** The mean leg, and how long its steps and how slow its falls are against a person's. */
	final double leg, size;
	/** How high the middle of its weight rides. */
	final double middle;
	/** One texel of its model. */
	final double pixel;
	/** Legs hardly longer than they are thick: there is no room for a knee to do much. */
	final boolean stubby;

	private BeastBuild(MeasuredRig rig, double scale) {
		double sum = 0.0, high = 0.0, thick = 0.0;
		for (int i = 0; i < 4; i++) {
			MeasuredRig.Limb limb = rig.limbs[i];
			x[i] = limb.px() * scale;
			z[i] = limb.pz() * scale;
			halfX[i] = limb.hx() * scale;
			halfZ[i] = limb.hz() * scale;
			length[i] = limb.reach() * scale;
			// (some models hang a thousandth of a block off the ground: it stands on it)
			y[i] = length[i];
			sum += length[i];
			high += y[i];
			thick += halfZ[i] * 2.0;
		}
		leg = sum / 4.0;
		size = leg / PERSON;
		midY = high / 4.0;
		midZ = (z[FR] + z[FL] + z[BR] + z[BL]) / 4.0;
		spine = (z[FR] + z[FL] - z[BR] - z[BL]) / 2.0;
		across = (x[FL] + x[BL] - x[FR] - x[BR]) / 2.0;
		middle = Math.max(rig.trunk.cy() * scale, leg);
		pixel = scale / 16.0;
		stubby = sum < 2.2 * thick;
	}

	/** The build of a measured body drawn {@code scale} times its model's own size, or null if it isn't one that steps on four legs. */
	public static BeastBuild of(MeasuredRig rig, double scale) {
		if (rig == null || rig.shape != RagdollRig.Shape.QUADRUPED || !(scale > 0.01 && scale < 100.0)) {
			return null;
		}
		for (int i = 0; i < 4; i++) {
			MeasuredRig.Limb limb = rig.limbs[i];
			if (limb.reach() * scale < SHORTEST || Math.abs(limb.py() - limb.reach()) > 0.05 || limb.hz() > limb.reach() || limb.hx() > limb.reach()) {
				return null;
			}
		}
		BeastBuild build = new BeastBuild(rig, scale);
		// the front legs in front, each on its own side, and the pairs clear of each other
		return build.spine > build.halfZ[FR] + build.halfZ[BR] && build.across > build.halfX[FR] + build.halfX[FL] - 1.0E-3 ? build : null;
	}

	public double leg() {
		return leg;
	}

	public double size() {
		return size;
	}

	public double pixel() {
		return pixel;
	}

	/** How far down leg {@code i} its knee or hock is, blocks. */
	public double joint(int i) {
		return length[i] * 0.5;
	}

	/** {@code k} 0 to 5: leg {@code i}'s joint x, y, z, half its thickness across and along, and its length. */
	public double legAt(int i, int k) {
		return switch (k) {
			case 0 -> x[i];
			case 1 -> y[i];
			case 2 -> z[i];
			case 3 -> halfX[i];
			case 4 -> halfZ[i];
			default -> length[i];
		};
	}

	/** The point the trunk turns about ({@link BeastPose#x}): on the middle line, this high and this far front. */
	public double pivotY() {
		return midY;
	}

	public double pivotZ() {
		return midZ;
	}
}
