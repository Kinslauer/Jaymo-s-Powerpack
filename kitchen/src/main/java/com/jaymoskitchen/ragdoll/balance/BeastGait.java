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
	/** How briskly it's picked up and set down (the less the brisker): low over the ground it would be seen to slide as it goes forward. */
	private static final double BRISK = 0.2;
	/** How much of its speed back a foot keeps as it's picked up and before it's set down. */
	private static final double EASES = 0.25;

	private double front, hind, halfFront, halfHind, backFront, aheadHind, texel;
	/** Where it is in its round (0 to 1), and how far that goes in a tick. */
	private double at, by, atO;
	private double down = 0.5, steps, stepsO, lift;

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

	/** The legs of {@code build}. */
	public void legs(BeastBuild build) {
		legs(build.length[0], build.halfZ[0], build.length[2], build.halfZ[2], build.inwards[0], build.inwards[2], build.pixel());
	}

	/** One tick at so many blocks a tick. */
	public void tick(double goes) {
		atO = at;
		stepsO = steps;
		double leg = (front + hind) * 0.5;
		if (leg <= 0.0) {
			return;
		}
		double far = goes / leg, most = Math.min(front * (REACHES + backFront), hind * (REACHES + aheadHind));
		down = far < RUN ? mix(WALKS, RUNS, (far - WALK) / (RUN - WALK)) : mix(RUNS, RACES, (far - RUN) / (RACE - RUN));
		steps = Math.min(steps + most * GROWS, most * Math.min(1.0, far / SLOW));
		double round = steps / Math.max(1.0E-6, down * goes);
		if (goes < 1.0E-4) {
			by = 0.0;
		} else if (round < QUICK) {
			by = 1.0 / QUICK;
			down = steps / (goes * QUICK);
		} else {
			by = 1.0 / round;
		}
		lift = mix(LIFTS, LIFTED, (far - WALK) / (RUN - WALK)) * texel * Math.min(1.0, far / SLOW);
		at += by;
		if (at >= 1.0) {
			at -= 1.0;
			atO -= 1.0;
		}
	}

	private static double mix(double a, double b, double by) {
		return a + (b - a) * Math.max(0.0, Math.min(1.0, by));
	}

	/** How far ahead of its joint leg {@code i}'s foot is (blocks), {@code ticks} after the last tick (under 0 before it). */
	public double ahead(int i, double ticks) {
		double u = round(i, ticks), far = ticks < 0.0 ? stepsO + (steps - stepsO) * (1.0 + ticks) : steps;
		// (towards the other pair no further than it may; the rest of it the other way)
		double length = i < 2 ? front : hind, in = Math.min(far * 0.5, (i < 2 ? backFront : aheadHind) * length);
		double to = i < 2 ? far - in : in, from = to - far;
		if (u < down) {
			return to - far * u / down;
		}
		double q = (u - down) / (1.0 - down), q2 = q * q, q3 = q2 * q, slope = -far / down * (1.0 - down) * EASES;
		return from + far * (3.0 * q2 - 2.0 * q3) + slope * (q3 - 2.0 * q2 + q + q3 - q2);
	}

	/** How high that foot is lifted off the ground then (blocks). */
	public double lift(int i, double ticks) {
		double u = round(i, ticks);
		return u < down ? 0.0 : lift * StrictMath.pow(Quat.sin(Math.PI * (u - down) / (1.0 - down)), BRISK);
	}

	/** Which way that leg hangs then (radians, back is over 0). */
	public double turn(int i, double ticks) {
		double length = i < 2 ? front : hind;
		return length > 0.0 ? -StrictMath.asin(Math.max(-0.95, Math.min(0.95, ahead(i, ticks) / length))) : 0.0;
	}

	/** How much lower than at rest a leg hanging {@code turn} has its joint (blocks; under 0 higher), for its foot to be where it is. */
	public double lower(int i, double ticks, double turn) {
		double length = i < 2 ? front : hind, half = i < 2 ? halfFront : halfHind;
		return length * (1.0 - Quat.cos(turn)) - half * Math.abs(Quat.sin(turn)) - lift(i, ticks);
	}

	/** How much of its round a tick takes: 0 if it stands. */
	public double by() {
		return by;
	}

	private double round(int i, double ticks) {
		double u = ticks < 0.0 ? at + (at - atO) * ticks : at + by * ticks;
		u += i == 0 || i == 3 ? 0.0 : 0.5;
		return u - Math.floor(u);
	}
}
