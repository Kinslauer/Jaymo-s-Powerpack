package com.jaymoskitchen.ragdoll.balance;

/**
 * How one on two legs walks with no foot sliding. The game swings legs to and fro by a cosine whatever the body does, and its feet
 * skate. Here a foot that's down stays on its spot in the world, whichever way the body goes over it, until the leg has
 * no more room, or its time is up; then it's picked up and set down ahead. How often follows from that: the faster it
 * goes and the shorter its legs, the quicker its steps.
 * <p>
 * Going sideways neither leg is brought past the other: the one on that side steps out, and the other closes up after it.
 * <p>
 * Lengths are in blocks. Plain sums and no allocation: one is kept for each body. Only ever drawn.
 */
public final class PersonGait {
	/** The share of the round a foot is down, walking and running, and how fast those are (legs a tick). */
	private static final double WALKS = 0.62, RUNS = 0.36, WALK = 0.14, RUN = 0.5;
	/** The quickest round (ticks): any faster and its legs only flicker. */
	private static final double QUICK = 7.0;
	/** Slower than this (legs a tick) its steps are the shorter, not the slower. */
	private static final double SLOW = 0.1;
	/** Of the way to how fast it goes now, in a tick. */
	private static final double EVENS = 0.7;
	/** No leg is left further behind than this (times its reach), whatever the other does. */
	private static final double FURTHEST = 1.35;
	/** How high a foot is lifted (texels), how briskly, and how far it has to go for all of that. */
	private static final double LIFTS = 0.7, BRISK = 12.0, SHORT = 2.0;
	/** How far a knee folds as its foot comes forward (radians): walking, and at a run. */
	private static final double FOLDS = 0.8, FOLDED = 1.1;
	/** And no further than so much for each tick its step takes: in a quick one the knee would be folded and straight again in a tick or two. */
	private static final double EACH = 0.16;
	/** Stopped, a foot that isn't under its hip (texels) still steps there, in rounds of so many ticks. */
	private static final double CLOSED = 0.3, CLOSES = 6.0;
	/** Moved further than this in a tick (blocks) it was put there. */
	private static final double PUT = 1.0;
	/** How much of the way to a new spot to come down on a foot in the air finds in a part of a tick: one that stops short brings it in by and by. */
	private static final double FINDS = 0.2;
	/** One that turns sets its feet down for where it'll face then, but for no more of a turn than this (radians), and a turn counts as one that lasts only bit by bit; what it'll have turned so many ticks after that counts too. */
	private static final double FACES = 0.8, TURNS = 0.5, HOLD = 2.0;
	/** A foot in the air goes round outside the one that's down where they'd meet (so near before or behind it, texels), no further out than this share of the leg. */
	private static final double MEETS = 4.0, PASSES = 2.0, ROUND = 0.5;
	/** A tick is gone through in so many parts. */
	private static final int PARTS = 4;

	private double leg, hip, reach, texel, sole;
	private double vx, vz, at, by, steps, down = 0.5;
	/** Which way it faced (radians) at the end of the last tick, and how fast that turns. */
	private double faced, turns;
	private boolean known, rested = true, stands = true;
	/** Each foot, the right and the left: where it is in the world, whether it's down, and how much of a round it has been. */
	private final double[] x = new double[2], z = new double[2], since = new double[2], to = new double[2], back = new double[2];
	private final boolean[] on = {true, true};
	/** Each in the air: where it was picked up, how far it has come (0 to 1), and how much of a round it takes. */
	private final double[] fromX = new double[2], fromZ = new double[2], come = new double[2], takes = new double[2];
	/** And how far from under its hip it is to come down, and how fast that hip goes there. */
	private final double[] aimX = new double[2], aimZ = new double[2], aimVx = new double[2], aimVz = new double[2];
	private final double[] high = new double[2], fold = new double[2];
	/** All that at the start of the last tick, after each part of it and at its end. */
	private final double[][] was = new double[2][4 * (PARTS + 1)];

	/** How long its legs are, how far its hips are from its middle, how far it swings a leg (share of it) and a texel of it. */
	public void legs(double leg, double hip, double reach, double texel) {
		this.leg = leg;
		this.hip = hip;
		this.reach = reach;
		this.texel = texel;
	}

	/** Half how wide its feet are: as the body turns over a foot that's down, that turns on the corner it stands on. */
	public void soles(double half) {
		this.sole = half;
	}

	/** It's somewhere else, or off its feet: it starts afresh. */
	public void leave() {
		known = false;
	}

	/** One tick in which it has gone from {@code x0}, {@code z0} to {@code x1}, {@code z1}, facing {@code yaw} (degrees). */
	public void tick(double x0, double z0, double x1, double z1, float yaw) {
		double goX = x1 - x0, goZ = z1 - z0, sin = Math.sin(Math.toRadians(yaw)), cos = Math.cos(Math.toRadians(yaw));
		if (leg <= 0.0) {
			return;
		}
		double faces = Math.toRadians(yaw);
		if (!known) {
			faced = faces;
			turns = 0.0;
		}
		double turned = faces - faced;
		turned -= Math.rint(turned / (2.0 * Math.PI)) * 2.0 * Math.PI;
		turns += (turned - turns) * TURNS;
		double from = faces - turned;
		faced = faces;
		if (!known || goX * goX + goZ * goZ > PUT * PUT) {
			known = rested = true;
			vx = goX * goX + goZ * goZ > PUT * PUT ? 0.0 : goX;
			vz = goX * goX + goZ * goZ > PUT * PUT ? 0.0 : goZ;
			steps = 0.0;
			home(x0, z0, sin, cos);
		} else {
			vx += (goX - vx) * EVENS;
			vz += (goZ - vz) * EVENS;
		}
		double goes = Math.sqrt(vx * vx + vz * vz), far = goes / leg;
		// (coming to a stand counts as standing once the body does)
		stands = far < 0.005 || goX * goX + goZ * goZ < 1.0E-8;
		double dx = stands ? 0.0 : vx / goes, dz = stands ? 0.0 : vz / goes, side = -dx * cos - dz * sin;
		if (stands) {
			if (rested) {
				if (!away(0, x1, z1, sin, cos) && !away(1, x1, z1, sin, cos)) {
					keep();
					return;
				}
				// turned on the spot: it steps round after itself, the foot on the side it turns to first
				rested = false;
				int first = turned > 0.0 ? 0 : 1;
				since[first] = 0.5;
				since[1 - first] = 0.0;
				at = first == 0 ? 0.5 : 0.0;
			}
			by = 1.0 / CLOSES;
			down = 0.5;
			steps = to[0] = to[1] = back[0] = back[1] = 0.0;
		} else {
			double most = reach * leg * (2.0 - Math.abs(side));
			steps = Math.min(steps + most, most * Math.min(1.0, far / SLOW));
			for (int i = 0; i < 2; i++) {
				double out = i == 0 ? side : -side, ahead = reach * leg * (1.0 - Math.max(0.0, -out)), behind = reach * leg * (1.0 - Math.max(0.0, out));
				to[i] = Math.max(steps - behind, Math.min(ahead, steps * 0.5));
				back[i] = to[i] - steps;
			}
			down = mix(WALKS, RUNS, (far - WALK) / (RUN - WALK));
			double round = steps / Math.max(1.0E-6, down * goes);
			if (round < QUICK) {
				by = 1.0 / QUICK;
				down = steps / (goes * QUICK);
			} else {
				by = 1.0 / round;
			}
			if (rested) {
				// it sets off with the leg on the side it goes to, or the same one each time
				rested = false;
				int first = side < -0.3 ? 1 : 0;
				at = first == 0 ? down : down - 0.5;
				since[first] = down;
				since[1 - first] = Math.max(0.0, down - 0.5);
			}
		}
		// (a step to the side is taken on a straight leg: the foot comes no further forward, and a knee folded a little pushes its thigh up into the trunk more than it shortens the leg)
		double folds = mix(FOLDS, FOLDED, (far - WALK) / (RUN - WALK)) * (1.0 - side * side);
		keep(0, 0);
		keep(1, 0);
		for (int k = 1; k <= PARTS; k++) {
			at += by / PARTS;
			at -= Math.floor(at);
			double u = (double) k / PARTS, cx = x0 + goX * u, cz = z0 + goZ * u;
			for (int i = 0; i < 2; i++) {
				part(i, cx, cz, from + turned * u, turned / PARTS, dx, dz, folds);
				keep(i, k);
			}
		}
		if (stands && on[0] && on[1] && !away(0, x1, z1, sin, cos) && !away(1, x1, z1, sin, cos)) {
			rested = true;
		}
	}

	/**
	 * Somebody else has its legs: by the end of the last tick they have foot {@code i} at {@code atX}, {@code atZ}, and it's down or in the air.
	 * To be told for both after every such tick; once they let go its walk goes on from there, a foot that's down staying where it is.
	 */
	public void met(int i, double atX, double atZ, boolean isDown) {
		x[i] = atX;
		z[i] = atZ;
		rested = false;
		on[i] = isDown;
		high[i] = fold[i] = 0.0;
		if (!isDown) {
			fromX[i] = atX;
			fromZ[i] = atZ;
			come[i] = 0.0;
			takes[i] = 1.0 - down;
			aimX[i] = Double.NaN;
		}
		since[i] = 0.0;
	}

	/** It stands, and foot {@code i} isn't quite under its hip: once it goes, its walk begins from there. To be told only before the tick in which it sets off. */
	public void stood(int i, double atX, double atZ) {
		if (known && rested && on[i]) {
			x[i] = atX;
			z[i] = atZ;
		}
	}

	/** After {@link #met} for both: the one that has been gone over further is the next to be lifted. {@code atX}, {@code atZ}: the middle of the body. */
	public void onwards(double atX, double atZ) {
		double goes = Math.sqrt(vx * vx + vz * vz);
		if (goes < 1.0E-4 || steps < 1.0E-4) {
			return;
		}
		int next = 0;
		for (int i = 0; i < 2; i++) {
			if (on[i]) {
				since[i] = down * Math.max(0.0, Math.min(1.0, (to[i] - ((x[i] - atX) * vx + (z[i] - atZ) * vz) / goes) / steps));
			}
			next = on[i] && (!on[next] || since[i] > since[next]) ? i : next;
		}
		at = since[next] - next * 0.5;
		at -= Math.floor(at);
	}

	/** How far to its right a foot's hip is. */
	private double side(int i) {
		return i == 0 ? hip : -hip;
	}

	private void home(double cx, double cz, double sin, double cos) {
		for (int i = 0; i < 2; i++) {
			x[i] = cx - side(i) * cos;
			z[i] = cz - side(i) * sin;
			on[i] = true;
			since[i] = high[i] = fold[i] = 0.0;
			for (int k = 0; k <= PARTS; k++) {
				keep(i, k);
			}
		}
	}

	/** Both stay as they are all through the tick. */
	private void keep() {
		for (int k = 0; k <= PARTS; k++) {
			keep(0, k);
			keep(1, k);
		}
	}

	private void keep(int i, int k) {
		double[] w = was[i];
		w[k * 4] = x[i];
		w[k * 4 + 1] = z[i];
		w[k * 4 + 2] = high[i];
		w[k * 4 + 3] = fold[i];
	}

	private boolean away(int i, double cx, double cz, double sin, double cos) {
		double offX = x[i] - cx + side(i) * cos, offZ = z[i] - cz + side(i) * sin;
		return offX * offX + offZ * offZ > CLOSED * CLOSED * texel * texel;
	}

	/** A part of a tick for foot {@code i} of a body that is at {@code cx}, {@code cz} by then and faces {@code faces}, {@code turned} further round than before. */
	private void part(int i, double cx, double cz, double faces, double turned, double dx, double dz, double folds) {
		double cos = Math.cos(faces), sin = Math.sin(faces), hx = cx - side(i) * cos, hz = cz - side(i) * sin, offX = x[i] - hx, offZ = z[i] - hz;
		if (on[i]) {
			if (turned != 0.0) {
				// a leg that leans stands on the edge next to its hip
				double a = offX * cos + offZ * sin > 0.0 ? -sole : sole, b = offZ * cos - offX * sin > 0.0 ? -sole : sole;
				double c = Math.cos(faces - turned) - cos, s = Math.sin(faces - turned) - sin;
				x[i] += a * c - b * s;
				z[i] += a * s + b * c;
				offX = x[i] - hx;
				offZ = z[i] - hz;
			}
			since[i] += by / PARTS;
			double off = offX * offX + offZ * offZ, most = FURTHEST * reach * leg;
			boolean behind = offX * dx + offZ * dz < back[i] - 1.0E-6 && on[1 - i] || off > most * most;
			if (stands ? since[i] >= down && off > CLOSED * CLOSED * texel * texel && on[1 - i] : since[i] >= down - 1.0E-6 || behind) {
				on[i] = false;
				fromX[i] = x[i];
				fromZ[i] = z[i];
				come[i] = 0.0;
				aimX[i] = aimZ[i] = Double.NaN;
				double u = at + i * 0.5, share = 1.0 - down;
				takes[i] = Math.max(share * 0.6, Math.min(share * 1.4, 1.0 - (u - Math.floor(u))));
			}
			return;
		}
		double q = come[i] = Math.min(1.0, come[i] + by / PARTS / takes[i]), rest = (1.0 - q) * takes[i] / by, go = q * q * (3.0 - 2.0 * q);
		// (where its hip will be as it comes down, if the body goes on as it does)
		double nextX = dx * to[i], nextZ = dz * to[i], goX = stands ? 0.0 : vx, goZ = stands ? 0.0 : vz, by = Double.isNaN(aimX[i]) ? 1.0 : FINDS;
		if (by == 1.0) {
			aimX[i] = aimZ[i] = aimVx[i] = aimVz[i] = 0.0;
		}
		aimX[i] += (nextX - aimX[i]) * by;
		aimZ[i] += (nextZ - aimZ[i]) * by;
		aimVx[i] += (goX - aimVx[i]) * by;
		aimVz[i] += (goZ - aimVz[i]) * by;
		double then = faces + Math.max(-FACES, Math.min(FACES, turns * (rest + HOLD)));
		double wantX = cx - side(i) * Math.cos(then) + aimX[i] + aimVx[i] * rest, wantZ = cz - side(i) * Math.sin(then) + aimZ[i] + aimVz[i] * rest;
		x[i] = fromX[i] + (wantX - fromX[i]) * go;
		z[i] = fromZ[i] + (wantZ - fromZ[i]) * go;
		double out = Math.min(across(i, cos, sin), ROUND * leg);
		if (out > 0.0) {
			out = i == 0 ? -out : out;
			x[i] += out * cos;
			z[i] += out * sin;
		}
		if (q >= 1.0 - 1.0E-6) {
			on[i] = true;
			since[i] = high[i] = fold[i] = 0.0;
			return;
		}
		double wayX = wantX - fromX[i], wayZ = wantZ - fromZ[i], all = Math.min(1.0, Math.sqrt(wayX * wayX + wayZ * wayZ) / (SHORT * texel));
		double up = Math.min(1.0, BRISK * q * (1.0 - q)), bend = 4.0 * q * (1.0 - q);
		high[i] = LIFTS * texel * up * (2.0 - up) * all;
		fold[i] = Math.min(folds, EACH * takes[i] / this.by) * bend * bend * (3.0 - 2.0 * bend) * all;
	}

	/** How far foot {@code i} would have to go out to its own side to be clear of the other, where the two meet. */
	private double across(int i, double cos, double sin) {
		double offX = x[i] - x[1 - i], offZ = z[i] - z[1 - i], ahead = Math.abs(offZ * cos - offX * sin), out = offX * cos + offZ * sin;
		double meets = Math.max(0.0, Math.min(1.0, 1.0 - (ahead - MEETS * texel) / (PASSES * texel)));
		return (2.0 * hip - (i == 0 ? -out : out)) * meets;
	}

	private static double mix(double a, double b, double by) {
		return a + (b - a) * Math.max(0.0, Math.min(1.0, by));
	}

	/** Whether it stands with both feet where they belong: the game's own pose is right then. */
	public boolean closed() {
		return !known || rested && stands;
	}

	/** Foot {@code i} (0 the right) {@code partial} of the way through the last tick: where it is in the world, how high, and how far its knee is folded. */
	public void foot(int i, double partial, double[] into) {
		double u = Math.max(0.0, Math.min(1.0, partial)) * PARTS;
		int k = Math.min(PARTS - 1, (int) u);
		for (int n = 0; n < 4; n++) {
			double a = was[i][k * 4 + n];
			into[n] = a + (was[i][k * 4 + 4 + n] - a) * (u - k);
		}
	}
}
