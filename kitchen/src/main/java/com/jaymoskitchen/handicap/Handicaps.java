/*
 * Ported from Limb by Limb (https://github.com/sh4de0/limb-by-limb, 0.2.0), limb/Handicaps.java.
 * Copyright (C) 2026 sh4de0 and the Limb by Limb contributors. LGPL-3.0-only (LICENSE_limb_by_limb).
 * Changed: our package; counted from the missing-parts mask (Powers' and Kitchen's bits) into nine shared values, so
 * reading one allocates nothing; only the mob's side (the player's is Jaymo's Powers' own copy).
 */
package com.jaymoskitchen.handicap;

/**
 * What missing limbs change in a mob's movement. The rules stack:
 * <ul>
 *   <li>one leg: {@link HandicapTuning#ONE_LEG_SPEED_FACTOR half} its speed, a weaker jump (drawn hopping);</li>
 *   <li>no legs: a crawl on the arms (drawn lying), slower with one, no jump;</li>
 *   <li>no limbs at all: no movement of its own.</li>
 * </ul>
 *
 * @param arms the arms present, 0 to 2
 * @param legs the legs present, 0 to 2
 */
public record Handicaps(int arms, int legs) {
	/** The Kitchen's (and Powers') bits for the four limbs. */
	public static final int RIGHT_ARM = 2, LEFT_ARM = 4, RIGHT_LEG = 8, LEFT_LEG = 16;
	public static final int ARMS = RIGHT_ARM | LEFT_ARM, LEGS = RIGHT_LEG | LEFT_LEG;
	private static final Handicaps[] ALL = new Handicaps[9];

	static {
		for (int arms = 0; arms <= 2; arms++) {
			for (int legs = 0; legs <= 2; legs++) {
				ALL[arms * 3 + legs] = new Handicaps(arms, legs);
			}
		}
	}

	/** From the parts {@code gone} (bits) a body has lost with nothing fitted in their place. */
	public static Handicaps of(int gone) {
		return ALL[(2 - Integer.bitCount(gone & ARMS)) * 3 + 2 - Integer.bitCount(gone & LEGS)];
	}

	/** Whether anything differs from a whole body's movement. */
	public boolean changesMovement() {
		return this.legs < 2;
	}

	public boolean isHopping() {
		return this.legs == 1;
	}

	public boolean isCrawling() {
		return this.legs == 0;
	}

	public boolean canJump() {
		return this.legs > 0;
	}

	/** Part of the usual ground speed left on one's feet (crawling has its own {@link #crawlSpeed}). */
	public double groundSpeedFactor() {
		return this.legs == 1 ? HandicapTuning.ONE_LEG_SPEED_FACTOR : 1;
	}

	/** Part of the usual jump's vertical speed. */
	public double jumpFactor() {
		return this.legs == 1 ? HandicapTuning.ONE_LEG_JUMP_FACTOR : 1;
	}

	/** Part of its usual speed a mob keeps: half on one leg, a crawl's share of a walk without legs. */
	public double mobSpeedFactor() {
		return this.legs > 0 ? groundSpeedFactor() : crawlSpeed() / HandicapTuning.WALK_SPEED;
	}

	/** Top speed of a crawl, in blocks per tick: on both arms, on one, or none. */
	public double crawlSpeed() {
		return switch (this.arms) {
			case 2 -> HandicapTuning.CRAWL_SPEED;
			case 1 -> HandicapTuning.ONE_ARM_CRAWL_SPEED;
			default -> 0;
		};
	}
}
