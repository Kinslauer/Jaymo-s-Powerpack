package com.jaymoskitchen.ragdoll.balance;

/**
 * A body on four legs at one instant: where its trunk is and where each foot is in the world. Two of them are mixed for the
 * time between ticks and only then are the legs worked out, so a foot that stands on a spot is on it in every frame.
 */
final class BeastFigure {
	/**
	 * How far a leg may be drawn up into its socket (texels), and at the most this share of itself. A knee bends by sixty degrees for
	 * the first texel that its foot comes up and by little for the next: so the socket takes most of the first, and the knee bends
	 * evenly with the height instead ({@link #drawn}).
	 */
	private static final double SLIDES = 0.8, SLIDES_OF = 0.14, STUBBY = 1.0;
	/**
	 * How far up it may go in passing (texels), where the knee would otherwise jump: the most that a knee's bend changes in a tick
	 * (radians), and how much more than in the tick before.
	 */
	private static final double PASSES = 0.92, TURNS = 0.22, MORE = 0.1;
	/** The furthest that a knee bends evenly, radians (the half of it is what the leg's upper part turns). */
	private static final double EVENLY = 1.3;
	/** How far a tipped sole's edge may be in the ground before the leg is lifted for it (texels): less than can be seen. */
	private static final double EDGE = 0.35;
	/** The most the lower half of a leg turns against the way from its joint to its sole, radians. */
	private static final double FOLDED = 1.25;

	/** The nearest a sole comes to its joint, as a share of the leg. */
	private static final double NEAREST = 0.5;

	double rootX, rootY, rootZ, yaw;
	boolean rest;
	/** The trunk's move at its pivot, body space, and its turn; the head's. */
	double x, y, z;
	final double[] turn = {0, 0, 0, 1}, head = {0, 0, 0, 1};
	/** Each foot's sole on the ground (or the lowest point of it in the air), in the world, and the way it points (degrees). */
	final double[] fx = new double[4], fy = new double[4], fz = new double[4], fyaw = new double[4];

	/** How far each knee is bent, and by how much more than the tick before (radians). */
	private final double[] folds = new double[4], turns = new double[4];

	private final double[] v = new double[3], q = new double[4], r = new double[4];

	void set(BeastFigure f) {
		rootX = f.rootX;
		rootY = f.rootY;
		rootZ = f.rootZ;
		yaw = f.yaw;
		rest = f.rest;
		x = f.x;
		y = f.y;
		z = f.z;
		Quat.copy(f.turn, 0, turn, 0);
		Quat.copy(f.head, 0, head, 0);
		for (int i = 0; i < 4; i++) {
			fx[i] = f.fx[i];
			fy[i] = f.fy[i];
			fz[i] = f.fz[i];
			fyaw[i] = f.fyaw[i];
			folds[i] = f.folds[i];
			turns[i] = f.turns[i];
		}
	}

	void mix(BeastFigure a, BeastFigure b, double t) {
		rest = a.rest && b.rest;
		rootX = a.rootX + (b.rootX - a.rootX) * t;
		rootY = a.rootY + (b.rootY - a.rootY) * t;
		rootZ = a.rootZ + (b.rootZ - a.rootZ) * t;
		yaw = a.yaw + Figure.wrap(b.yaw - a.yaw) * t;
		x = a.x + (b.x - a.x) * t;
		y = a.y + (b.y - a.y) * t;
		z = a.z + (b.z - a.z) * t;
		Quat.lerp(a.turn, 0, b.turn, 0, t, turn, 0);
		Quat.lerp(a.head, 0, b.head, 0, t, head, 0);
		for (int i = 0; i < 4; i++) {
			fx[i] = a.fx[i] + (b.fx[i] - a.fx[i]) * t;
			fy[i] = a.fy[i] + (b.fy[i] - a.fy[i]) * t;
			fz[i] = a.fz[i] + (b.fz[i] - a.fz[i]) * t;
			fyaw[i] = a.fyaw[i] + Figure.wrap(b.fyaw[i] - a.fyaw[i]) * t;
			folds[i] = a.folds[i] + (b.folds[i] - a.folds[i]) * t;
		}
	}

	/** Where leg {@code i}'s joint is, body space, into {@code out}. */
	void hip(BeastBuild b, int i, double[] out) {
		out[0] = b.x[i];
		out[1] = b.y[i] - b.midY;
		out[2] = b.z[i] - b.midZ;
		Quat.rotate(turn, 0, out, 0);
		out[0] += x;
		out[1] += y + b.midY;
		out[2] += z + b.midZ;
	}

	/** How far over its contact the middle of a sole tipped by these angles is carried, blocks. */
	static double raise(BeastBuild b, int i, double along, double across) {
		double up = b.halfZ[i] * Math.abs(Quat.sin(along)) * Quat.cos(across) + b.halfX[i] * Math.abs(Quat.sin(across));
		return Math.max(0.0, up - EDGE * b.pixel);
	}

	/** Where leg {@code i}'s foot is from its joint, the way the foot points, into {@code out}; the joint is left in {@link #v}. */
	private void foot(BeastBuild b, int i, double sn, double cs, double[] out) {
		hip(b, i, v);
		double wx = fx[i] - rootX, wz = fz[i] - rootZ;
		double bx = wx * cs + wz * sn - v[0], bz = wz * cs - wx * sn - v[2];
		double own = -Math.toRadians(Figure.wrap(fyaw[i] - yaw)), so = Quat.sin(own), co = Quat.cos(own);
		out[0] = bx * co - bz * so;
		out[1] = Math.min(fy[i] - rootY - v[1], -NEAREST * b.length[i]);
		out[2] = bx * so + bz * co;
		out[3] = own;
	}

	private final double[] at = new double[4];

	/** Once this tick's feet and trunk are known: how far its knees bend, from where they were at the last ({@code before}). */
	void knees(BeastBuild b, BeastFigure before) {
		double a = Math.toRadians(yaw), sn = Quat.sin(a), cs = Quat.cos(a);
		for (int i = 0; i < 4; i++) {
			if (rest || b.stubby) {
				folds[i] = turns[i] = 0.0;
				continue;
			}
			foot(b, i, sn, cs, at);
			double l = b.length[i], shorter = Math.max(0.0, l - straight(b, i, at[0], at[1], at[2]));
			double most = Math.min(SLIDES * b.pixel, SLIDES_OF * l), was = before.folds[i], turned = before.turns[i];
			double by = bends(l, shorter - drawn(l, shorter, most)) - was;
			by = Math.max(-TURNS, Math.min(TURNS, Math.max(Math.min(turned, 0.0) - MORE, Math.min(Math.max(turned, 0.0) + MORE, by))));
			folds[i] = Math.max(bends(l, shorter - Math.min(PASSES * b.pixel, SLIDES_OF * l)), Math.min(bends(l, shorter), was + by));
			turns[i] = folds[i] - was;
		}
	}

	/** How far a knee is bent in a leg {@code l} long that is so much {@code shorter} by it. */
	private static double bends(double l, double shorter) {
		return shorter <= 0.0 ? 0.0 : 2.0 * StrictMath.acos(Math.max(0.0, 1.0 - shorter / l));
	}

	/** Works out the whole pose. */
	void pose(BeastBuild b, BeastPose out) {
		out.rootX = rootX;
		out.rootY = rootY;
		out.rootZ = rootZ;
		out.yaw = (float) yaw;
		if (rest) {
			out.rest();
			return;
		}
		out.x = x;
		out.y = y;
		out.z = z;
		Quat.copy(turn, 0, out.turn, 0);
		Quat.copy(head, 0, out.head, 0);
		double a = Math.toRadians(yaw), sn = Quat.sin(a), cs = Quat.cos(a);
		for (int i = 0; i < 4; i++) {
			foot(b, i, sn, cs, at);
			double hx = v[0], hy = v[1], hz = v[2], own = at[3];
			leg(b, i, at[0], at[1], at[2]);
			Quat.turn(0.0, own, 0.0, q, 0);
			Quat.turn(0.0, 0.0, across, r, 0);
			Quat.mul(q, 0, r, 0, q, 0);
			Quat.turn(-thigh, 0.0, 0.0, r, 0);
			Quat.mul(q, 0, r, 0, out.legTurn, i * 4);
			out.bend[i] = thigh - shin;
			// (drawn up into its socket along itself)
			v[0] = 0.0;
			v[1] = drawnUp;
			v[2] = 0.0;
			Quat.turn(-lying, 0.0, 0.0, r, 0);
			Quat.mul(q, 0, r, 0, r, 0);
			Quat.rotate(r, 0, v, 0);
			out.legX[i] = hx + v[0] - b.x[i];
			out.legY[i] = hy + v[1] - b.y[i];
			out.legZ[i] = hz + v[2] - b.z[i];
		}
	}

	/** What {@link #leg} found: how far out the leg swings, its two halves' angles forward of straight down, and how far it is drawn up. */
	private double across, thigh, shin, lying, drawnUp;
	private double soleY, soleZ, soleX;

	/** The middle of a sole with its contact at (x, y, z), its leg leaning by these. */
	private void sole(BeastBuild b, int i, double px, double py, double pz, double along, double out) {
		double c = Quat.cos(along), k = Quat.cos(out);
		soleX = px - Math.signum(out) * b.halfX[i] * (1.0 - k);
		soleZ = pz - Math.signum(along) * b.halfZ[i] * (1.0 - c);
		soleY = py + raise(b, i, along, out);
	}

	/** How far the joint is from the sole with the leg straight, the lower edge of the sole on the contact. */
	private double straight(BeastBuild b, int i, double px, double py, double pz) {
		double l = b.length[i];
		double out = StrictMath.atan2(px, Math.max(1.0E-3, -py)), along = StrictMath.atan2(pz, Math.sqrt(px * px + py * py));
		double down = l;
		for (int k = 0; k < 5; k++) {
			sole(b, i, px, py, pz, along, out);
			out = StrictMath.atan2(soleX, Math.max(1.0E-3, -soleY));
			down = Math.sqrt(soleX * soleX + soleY * soleY);
			along = StrictMath.atan2(soleZ, down);
		}
		across = out;
		thigh = shin = lying = along;
		drawnUp = 0.0;
		return Math.sqrt(down * down + soleZ * soleZ);
	}

	private void leg(BeastBuild b, int i, double px, double py, double pz) {
		double l = b.length[i], half = l * 0.5, d = straight(b, i, px, py, pz), along = lying;
		if (b.stubby) {
			// (hardly longer than it's thick, a leg has no knee to fold: that is all it gives)
			drawnUp = Math.max(0.0, Math.min(STUBBY * b.pixel, l - d));
			return;
		}
		if (l - d < 1.0E-4) {
			return;
		}
		double slide = Math.max(0.0, Math.min(l - d - l * (1.0 - Quat.cos(folds[i] * 0.5)), Math.min(PASSES * b.pixel, SLIDES_OF * l)));
		// the joint drawn up, the lower half tipped till the upper half just reaches it
		drawnUp = slide;
		double bendsTo = i < 2 ? -1.0 : 1.0;
		double jy = slide * Quat.cos(along), jz = -slide * Quat.sin(along);
		double low = 0.0, high = FOLDED;
		for (int k = 0; k < 18; k++) {
			double m = (low + high) * 0.5, s = along + bendsTo * m;
			if (reach(b, i, px, py, pz, s, half, jy, jz) < half) {
				low = m;
			} else {
				high = m;
			}
		}
		shin = along + bendsTo * (low + high) * 0.5;
		reach(b, i, px, py, pz, shin, half, jy, jz);
		thigh = StrictMath.atan2(kneeZ, kneeDown);
	}

	/** How much of it a leg {@code l} long that has to be {@code shorter} is drawn up, {@code most} at the most: what its evenly bending knee leaves. */
	private static double drawn(double l, double shorter, double most) {
		double bends = Math.min(EVENLY, shorter * Math.sqrt(2.0 / (l * most)));
		return Math.max(0.0, Math.min(most, shorter - l * (1.0 - Quat.cos(bends * 0.5))));
	}

	private double kneeZ, kneeDown;

	/** How far the knee is from the joint, in the leg's own plane, with its lower half leaning by {@code s}. */
	private double reach(BeastBuild b, int i, double px, double py, double pz, double s, double half, double jy, double jz) {
		sole(b, i, px, py, pz, s, across);
		double down = Math.sqrt(soleX * soleX + soleY * soleY);
		kneeDown = down - half * Quat.cos(s) + jy;
		kneeZ = soleZ - half * Quat.sin(s) - jz;
		return Math.sqrt(kneeDown * kneeDown + kneeZ * kneeZ);
	}
}
