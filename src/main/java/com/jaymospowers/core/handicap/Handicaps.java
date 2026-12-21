/*
 * Ported from Limb by Limb (https://github.com/sh4de0/limb-by-limb, 0.2.0), limb/Handicaps.java.
 * Copyright (C) 2026 sh4de0 and the Limb by Limb contributors. LGPL-3.0-only (src/main/resources/licenses/LICENSE_limb_by_limb).
 * Changed: counted from Dismember's missing-parts mask (with fitted prosthetics counting as limbs) instead of its Limb
 * set, into nine shared values (no allocation); the mob speed and the crawl's top speed are left to Kitchen's copy and to
 * our attribute-paced crawl (Crutches).
 */
package com.jaymospowers.core.handicap;

import com.jaymospowers.core.Dismember;

/**
 * What a player's missing limbs change in its own movement. Only what depends on the legs, and on having no limb at all.
 * The rules stack:
 * <ul>
 *   <li>one leg: hopping on the foot left, at {@link HandicapTuning#ONE_LEG_SPEED_FACTOR half} the ground speed, with a
 *       weaker jump, never chained;</li>
 *   <li>no legs: crawling on the arms (our own crawl, {@code Crutches} lays the player down), slower with one, no jump;</li>
 *   <li>no limbs at all: no movement of one's own, the body only turns with the camera.</li>
 * </ul>
 * A value, no state.
 *
 * @param arms the arms present, 0 to 2
 * @param legs the legs present, 0 to 2
 */
public record Handicaps(int arms, int legs) {
	/** Every value there is (arms times three plus legs), so reading one allocates nothing. */
	private static final Handicaps[] ALL = new Handicaps[9];

	static {
		for (int arms = 0; arms <= 2; arms++) {
			for (int legs = 0; legs <= 2; legs++) {
				ALL[arms * 3 + legs] = new Handicaps(arms, legs);
			}
		}
	}

	/** A whole body. */
	public static final Handicaps WHOLE = ALL[8];

	/** From the parts {@code gone} (Dismember bits) a body has lost and has nothing fitted in place of. */
	public static Handicaps of(int gone) {
		return ALL[(2 - Integer.bitCount(gone & Dismember.ARMS)) * 3 + 2 - Integer.bitCount(gone & Dismember.LEGS)];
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

	/** Whether the movement keys do anything. */
	public boolean canMove() {
		return this.legs > 0 || this.arms > 0;
	}

	public boolean canJump() {
		return this.legs > 0;
	}

	/** Whether jumps may follow one another as usual: held jump key, sprint jump's boost. */
	public boolean canChainJumps() {
		return this.legs == 2;
	}

	/** Part of the usual ground speed left on one's feet. */
	public double groundSpeedFactor() {
		return this.legs == 1 ? HandicapTuning.ONE_LEG_SPEED_FACTOR : 1;
	}

	/** Part of the usual jump's vertical speed. */
	public double jumpFactor() {
		return this.legs == 1 ? HandicapTuning.ONE_LEG_JUMP_FACTOR : 1;
	}

	/** Part of a two-armed crawl's pace left: on both arms, on one, or none. */
	public double crawlShare() {
		return switch (this.arms) {
			case 2 -> 1.0;
			case 1 -> HandicapTuning.ONE_ARM_CRAWL_SHARE;
			default -> 0.0;
		};
	}
}
