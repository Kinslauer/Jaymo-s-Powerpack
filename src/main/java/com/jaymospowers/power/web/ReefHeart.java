package com.jaymospowers.power.web;

import net.minecraft.util.Mth;

/**
 * The Black Reef's heart (Andy's pick, 2026-12-29): twice a minute it beats, and red light climbs its veins from the bottom of the
 * world to the top and shows the whole land for a few seconds. Between beats there's only the light you carry. The same beat is
 * seen from out in the dark, all over the ball of it. Told by the game's own time, so nothing is kept or sent and every player sees
 * the same one.
 */
public final class ReefHeart {
	// ---- tuning ----
	/** From one beat to the next (ticks), how long the light takes from the bottom to the top, how fast it comes up at any one place, and how long it takes to go. */
	public static final int EVERY = 600, CLIMBS = 26, RISES = 8, FADES = 90;
	/** The second thump comes this long after the first (ticks), and how much of the light the first brings. */
	public static final int SECOND = 22;
	private static final float FIRST = 0.55F;

	private ReefHeart() {
	}

	/** How bright its light is (0 to 1) at {@code time} (the game's, with the part of a tick) at a place {@code height} of the way up (0 the bottom, 1 the top). */
	public static float glow(double time, double height) {
		double since = Mth.positiveModulo(time, EVERY) - CLIMBS * Mth.clamp(height, 0.0, 1.0);
		if (since <= 0.0) {
			return 0.0F;
		}
		return FIRST * thump(since) + (1.0F - FIRST) * thump(since - SECOND);
	}

	private static float thump(double since) {
		if (since <= 0.0) {
			return 0.0F;
		}
		float up = (float) Math.min(1.0, since / RISES), down = (float) Mth.clamp(1.0 - (since - RISES) / FADES, 0.0, 1.0);
		return up * up * (3.0F - 2.0F * up) * down * down;
	}

	/** Whether a beat starts on this tick. */
	public static boolean beats(long time) {
		return Math.floorMod(time, (long) EVERY) == 0L;
	}

	/** Whether the second thump of one falls on this tick. */
	public static boolean second(long time) {
		return Math.floorMod(time, (long) EVERY) == SECOND;
	}
}
