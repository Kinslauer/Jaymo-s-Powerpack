package com.jaymoskitchen.ragdoll.balance;

/**
 * How one on four legs walks and runs with no foot sliding. The game swings legs to and fro by a cosine, as fast for short legs as for
 * long ones, and its feet skate. Here a foot on the ground goes back under the body just as fast as the body goes forward, as far as
 * its leg has room to, and is then picked up and brought forward again. How often follows from that: the faster it goes and
 * the shorter its legs, the quicker; and the faster, the less of the time each foot is down. Legs across from each other go together,
 * as in the game.
 * <p>
 * Lengths are in blocks. Plain sums and no allocation: one is kept for each body.
 */
public final class BeastGait {
	/** How far forward a foot is set down, and how far back a hind one is left, at the most (share of the leg). */
	private static final double REACHES = 0.5;
	/** The share of the round a foot is down: walking, running and racing, and how fast those are (legs a tick). */
	private static final double WALKS = 0.62, RUNS = 0.36, RACES = 0.22, WALK = 0.14, RUN = 0.5, RACE = 1.1;
	/** The quickest round (ticks): any faster and its legs only flicker. Going faster than that its feet are down for less of it. */
	private static final double QUICK = 7.0;
	/** Slower than this (legs a tick) its steps are the shorter, not the slower. */
	private static final double SLOW = 0.1;
	/** How much longer its steps get in a tick (its own share of the longest), as it sets off. */
	private static final double GROWS = 1.0;
	/** How high a foot is lifted (texels): walking, and at a run. */
	private static final double LIFTS = 0.9, LIFTED = 1.1;
	/** How briskly it's picked up and set down: low over the ground it would be seen to slide as it goes forward. */
	private static final double BRISK = 12.0;
	/** How much of its speed back a foot keeps as it's picked up and before it's set down: walking, and as it flies. */
	private static final double EASES = 0.25, FLIES = 1.0;
	/**
	 * Going faster than this (legs a tick) no foot could go back with the ground but by flinging the leg from one end of its swing to the
	 * other in a tick: it only touches the ground, for so long (ticks), and is in the air for the rest.
	 */
	private static final double FLINGS = 0.6, TOUCHES = 0.9;
	/** But so short that none is on the ground at the end of two ticks running: the ground goes by under it faster than it can go. */
	private static final double TAPS = 0.5;
	/** Off from a stand faster than this (legs in the first tick) it leaps: the feet that would push off would be flung back. */
	private static final double LEAPS = 0.35;
	/** Stopped, a foot that isn't under its joint (texels) still steps there, in rounds of so many ticks. */
	private static final double CLOSED = 0.3, CLOSES = 6.0;
	/** A tick is gone through in so many parts. */
	private static final int PARTS = 4;

	private double front, hind, halfFront, halfHind, offFront, offHind, backFront, aheadHind, texel;
	/** Where it is in its round (0 to 1), and how far that goes in a tick. */
	private double at, by;
	private double down = 0.5, steps, lift, back, eases;
	private boolean stands = true, rested = true, flies;
	/** Each foot: how far ahead of its joint it is, how high, whether it's on the ground, and how much of a round it has been. */
	private final double[] place = new double[4], high = new double[4], since = {0.0, 0.5, 0.5, 0.0};
	private final boolean[] on = {true, true, true, true};
	/** Each foot in the air: where it was picked up, how far it has come (0 to 1), and how much of a round it takes. */
	private final double[] from = new double[4], come = new double[4], takes = new double[4];
	/** How far ahead and how high each has been in the last tick: at its start, after each part of it and at its end. */
	private final double[] places = new double[4 * (PARTS + 1)], highs = new double[4 * (PARTS + 1)];

	/**
	 * Its legs: how long and half how thick, the front ones and the hind ones, and how far they may swing towards each other (radians,
	 * without limit if infinite); and a texel of it.
	 */
	public void legs(double front, double halfFront, double hind, double halfHind, double backFront, double aheadHind, double texel) {
		this.front = front;
		this.hind = hind;
		this.halfFront = halfFront;
		this.halfHind = halfHind;
		this.backFront = Math.min(REACHES, StrictMath.sin(Math.min(Math.PI / 2.0, backFront)));
		this.aheadHind = Math.min(REACHES, StrictMath.sin(Math.min(Math.PI / 2.0, aheadHind)));
		this.texel = texel;
	}

	/** How far behind its joint the middle of a leg is (blocks), the front ones and the hind ones: none unless said. */
	public void off(double front, double hind) {
		offFront = front;
		offHind = hind;
	}

	/** The legs of {@code build}. */
	public void legs(BeastBuild build) {
		legs(build.length[0], build.halfZ[0], build.length[2], build.halfZ[2], build.inwards[0], build.inwards[2], build.pixel());
	}

	/** One tick at so many blocks a tick. */
	public void tick(double goes) {
		tick(goes, goes);
	}

	/** One tick at so many blocks a tick, evened out, in which it has gone {@code went}: that's how far the ground goes back under it. */
	public void tick(double goes, double went) {
		double leg = (front + hind) * 0.5;
		if (leg <= 0.0) {
			return;
		}
		double far = goes / leg, most = Math.min(front * (REACHES + backFront), hind * (REACHES + aheadHind));
		stands = goes < 1.0E-4;
		down = far < RUN ? mix(WALKS, RUNS, (far - WALK) / (RUN - WALK)) : mix(RUNS, RACES, (far - RUN) / (RACE - RUN));
		steps = Math.min(steps + most * GROWS, most * Math.min(1.0, far / SLOW));
		back = went;
		eases = EASES;
		double round = steps / Math.max(1.0E-6, down * goes);
		if (stands) {
			by = 1.0 / CLOSES;
			down = 0.5;
		} else if (far > FLINGS) {
			by = 1.0 / QUICK;
			back = Math.min(went, FLINGS * leg);
			for (int i = 0; i < 4 && !flies; i++) {
				// (those on the ground as it gets so fast are left behind, and picked up)
				since[i] = 1.0;
			}
			steps = Math.min(steps, back * TOUCHES);
			down = TAPS / QUICK;
			eases = FLIES;
		} else if (round < QUICK) {
			by = 1.0 / QUICK;
			down = steps / (goes * QUICK);
		} else {
			by = 1.0 / round;
		}
		flies = far > FLINGS;
		lift = mix(LIFTS, LIFTED, (far - WALK) / (RUN - WALK)) * texel;
		if (rested && !stands) {
			// it sets off in the middle of a step, two feet on the ground and the other two picked up, and the same way each time
			at = since[0] = since[3] = down * 0.5;
			since[1] = since[2] = down;
			if (went > LEAPS * leg) {
				since[0] = since[3] = down;
			}
			rested = false;
		}
		for (int i = 0; i < 4; i++) {
			places[i * (PARTS + 1)] = place[i];
			highs[i * (PARTS + 1)] = high[i];
		}
		for (int k = 1; k <= PARTS; k++) {
			at += by / PARTS;
			at -= Math.floor(at);
			for (int i = 0; i < 4; i++) {
				part(i, at);
				places[i * (PARTS + 1) + k] = place[i];
				highs[i * (PARTS + 1) + k] = high[i];
			}
		}
		rested |= closed();
	}

	/** Whether it stands with every foot where it belongs. */
	public boolean closed() {
		return stands && !away(0) && !away(1) && !away(2) && !away(3);
	}

	private boolean away(int i) {
		return !on[i] || Math.abs(place[i]) > CLOSED * texel;
	}

	/** A part of a tick for foot {@code i}, {@code at} where the round is. */
	private void part(int i, double at) {
		// (towards the other pair no further than it may; the rest of it the other way)
		double length = i < 2 ? front : hind, far = stands ? 0.0 : steps, in = Math.min(far * 0.5, (i < 2 ? backFront : aheadHind) * length);
		double to = i < 2 ? far - in : in;
		if (on[i]) {
			place[i] -= back / PARTS;
			since[i] += by / PARTS;
			// (never one of each pair at once, but where the leg can go no further)
			boolean behind = place[i] < to - far - 1.0E-6 && on[i ^ 1] || place[i] < -REACHES * 1.3 * length;
			if (stands ? since[i] >= down && Math.abs(place[i]) > CLOSED * texel && on[i ^ 1] : since[i] >= down - 1.0E-6 || behind) {
				on[i] = false;
				from[i] = place[i];
				come[i] = 0.0;
				double u = at + (i == 0 || i == 3 ? 0.0 : 0.5), share = 1.0 - down;
				takes[i] = Math.max(share * 0.6, Math.min(share * 1.4, 1.0 - (u - Math.floor(u))));
			}
			return;
		}
		double q = come[i] += by / PARTS / takes[i];
		if (q >= 1.0 - 1.0E-6) {
			on[i] = true;
			since[i] = 0.0;
			place[i] = to;
			high[i] = 0.0;
			return;
		}
		double q2 = q * q, q3 = q2 * q, slope = -back * takes[i] / by * eases;
		place[i] = from[i] + (to - from[i]) * (3.0 * q2 - 2.0 * q3) + slope * (q3 - 2.0 * q2 + q + q3 - q2);
		double up = Math.min(1.0, BRISK * q * (1.0 - q));
		high[i] = lift * up * (2.0 - up) * (eases > EASES ? 1.0 : Math.min(1.0, Math.abs(to - from[i]) / (2.0 * texel)));
	}

	private static double mix(double a, double b, double by) {
		return a + (b - a) * Math.max(0.0, Math.min(1.0, by));
	}

	/** How far ahead of its joint leg {@code i}'s foot is (blocks), {@code ticks} after the last tick (under 0 before it). */
	public double ahead(int i, double ticks) {
		if (ticks <= 0.0) {
			return in(places, i, ticks);
		}
		// (gone on with as it goes now, and put back)
		double p = place[i], h = high[i], s = since[i], f = from[i], c = come[i], t = takes[i], u = at;
		boolean o = on[i];
		for (int k = (int) Math.round(ticks * PARTS); k > 0; k--) {
			u += by / PARTS;
			part(i, u - Math.floor(u));
		}
		double out = place[i];
		place[i] = p;
		high[i] = h;
		since[i] = s;
		from[i] = f;
		come[i] = c;
		takes[i] = t;
		on[i] = o;
		return out;
	}

	private static double in(double[] of, int i, double ticks) {
		double u = Math.max(0.0, 1.0 + ticks) * PARTS;
		int k = Math.min(PARTS - 1, (int) u), n = i * (PARTS + 1) + k;
		return of[n] + (of[n + 1] - of[n]) * (u - k);
	}

	/** How high that foot is lifted off the ground then (blocks; no later than the last tick). */
	public double lift(int i, double ticks) {
		return in(highs, i, Math.min(0.0, ticks));
	}

	/** Which way that leg hangs then (radians, back is over 0): so that the edge it stands on, heel or toe, is where the foot belongs. */
	public double turn(int i, double ticks) {
		double length = i < 2 ? front : hind, ahead = ahead(i, ticks);
		if (length <= 0.0) {
			return 0.0;
		}
		double z = edge(i, ahead < 0.0), r = Math.sqrt(length * length + z * z);
		return StrictMath.asin(Math.max(-0.95, Math.min(0.95, (z - ahead) / r))) - StrictMath.atan2(z, length);
	}

	/** How much lower than at rest a leg hanging {@code turn} has its joint (blocks; under 0 higher), for its foot to be where it is. */
	public double lower(int i, double ticks, double turn) {
		double length = i < 2 ? front : hind;
		// (only ever drawn: StrictMath's, which the engine goes by, make an array now and then)
		return length * (1.0 - Math.cos(turn)) + edge(i, turn > 0.0) * Math.sin(turn) - lift(i, ticks);
	}

	/** How far behind its joint the edge is that a leg stands on: the front one if it's {@code back}, or the hind one. */
	private double edge(int i, boolean back) {
		double half = i < 2 ? halfFront : halfHind;
		return (i < 2 ? offFront : offHind) + (back ? -half : half);
	}

	/** How much of its round a tick takes: 0 if it stands. */
	public double by() {
		return stands ? 0.0 : by;
	}
}
