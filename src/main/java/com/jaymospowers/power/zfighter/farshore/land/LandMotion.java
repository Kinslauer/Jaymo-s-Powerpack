package com.jaymospowers.power.zfighter.farshore.land;

/**
 * How a {@link LandPiece} moves. Everything here is worked out from how long it has been moving and nothing else, so the server and
 * everyone watching have it in the same place without being told where it is.
 */
public enum LandMotion {
	STILL,
	/** All of it rises and settles, slowly. */
	RISES,
	/** One swell after another runs along it from end to end; the rest lies still. */
	SWELLS,
	/** It turns, level, about its middle. */
	TURNS,
	/** It leans over one way, then the other. */
	LEANS,
	/** One swell runs through the real ground, once, lifting its own blocks as it goes by ({@link LandPiece.Ground}). */
	ROLLS;

	/** How long it takes to get going (ticks). */
	private static final double GATHERS = 40.0;
	private static final double RISE = 3.0, RISE_EVERY = 130.0, TURN = Math.toRadians(0.6), LEAN = Math.toRadians(14.0), LEAN_EVERY = 240.0;
	/**
	 * A swell: how high, how far from its middle to its foot, and how far it goes in a tick (blocks). Two columns side by side are never more
	 * than half a block apart, so it's walked over without jumping.
	 */
	static final double SWELL = 2.0, SWELL_FOOT = 6.5, SWELL_SPEED = 0.25;

	private static double gathers(double age) {
		double t = Math.clamp(age / GATHERS, 0.0, 1.0);
		return t * t * (3.0 - 2.0 * t);
	}

	/** How far up all of it is, {@code age} ticks in (blocks). */
	double up(double age) {
		return this == RISES && age > 0.0 ? RISE * 0.5 * (1.0 - Math.cos(age * Math.PI * 2.0 / RISE_EVERY)) * gathers(age) : 0.0;
	}

	/** How far round it has turned (radians, anticlockwise from above). */
	double turn(double age) {
		if (this != TURNS || age <= 0.0) {
			return 0.0;
		}
		return TURN * (age < GATHERS ? age * age / (2.0 * GATHERS) : age - GATHERS / 2.0);
	}

	/** How far over it leans, its far end up (radians). */
	double lean(double age) {
		return this == LEANS && age > 0.0 ? LEAN * Math.sin(age * Math.PI * 2.0 / LEAN_EVERY) * gathers(age) : 0.0;
	}

	/** How far up the column {@code x} from the middle is by itself, on a piece {@code half} long each way (blocks). */
	double lift(double x, double half, double age) {
		if (this != SWELLS || age <= 0.0) {
			return 0.0;
		}
		double run = 2.0 * (half + SWELL_FOOT), from = x + half + SWELL_FOOT - age * SWELL_SPEED % run;
		if (Math.abs(from) >= SWELL_FOOT) {
			return 0.0;
		}
		return SWELL * 0.5 * (1.0 + Math.cos(from / SWELL_FOOT * Math.PI));
	}
}
