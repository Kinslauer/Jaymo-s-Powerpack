package com.jaymospowers.power.web;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * How short a swing's rope has to be to carry you over the ground instead of into it. On a taut rope the hands go round
 * the anchor on a circle, so over any spot the arc's height is known; where that would put the feet lower than
 * {@link #CLEAR} above the ground there, the rope is taken in by just as much as lifts the arc over it.
 */
public final class WebGroundClear {
	/** The least room (blocks) kept between the feet and the ground. */
	public static final double CLEAR = 0.9;
	/** The most rope taken in per tick (blocks). */
	public static final double TAKE_IN = 0.55;
	/** How many ticks ahead along the swing the ground is looked at. */
	private static final int[] AHEAD = {2, 5, 9};
	/** Slower than this sideways (blocks/tick) you're climbing down or hanging, not swinging: the ground is left to you. */
	public static final double SWINGING = 0.35;

	private WebGroundClear() {
	}

	/** How many ticks ahead to look, one entry for each look. */
	public static int[] ahead() {
		return AHEAD;
	}

	/**
	 * The rope that carries the feet {@link #CLEAR} over {@code ground} at {@code x}, {@code z}, when {@code rope} is out now
	 * and it holds you {@code hands} above the feet. {@code rope} itself when that's already clear, when the spot is out of
	 * the rope's reach, or when no rope from there could do it (the anchor is too low).
	 */
	public static double rope(Vec3 anchor, double rope, double hands, double x, double z, double ground, double least) {
		double dx = x - anchor.x, dz = z - anchor.z;
		double flat = dx * dx + dz * dz;
		if (flat >= rope * rope) {
			return rope;
		}
		double low = anchor.y - Math.sqrt(rope * rope - flat) - hands;
		double want = ground + CLEAR;
		double drop = anchor.y - hands - want;
		if (low >= want || drop <= 0.0) {
			return rope;
		}
		return Mth.clamp(Math.sqrt(flat + drop * drop), Math.min(least, rope), rope);
	}
}
