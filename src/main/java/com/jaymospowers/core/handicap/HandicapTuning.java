/*
 * Ported from Limb by Limb (https://github.com/sh4de0/limb-by-limb, 0.2.0), limb/HandicapTuning.java.
 * Copyright (C) 2026 sh4de0 and the Limb by Limb contributors. LGPL-3.0-only (src/main/resources/licenses/LICENSE_limb_by_limb).
 * Changed: our package; the one-arm crawl kept as a share of the two-arm crawl for our own attribute-paced crawl.
 */
package com.jaymospowers.core.handicap;

/**
 * Settings of what missing legs (and, without legs, arms) change in a player's own movement ({@link Handicaps}). Speeds in
 * blocks per tick.
 */
public final class HandicapTuning {

	private HandicapTuning() {
	}

	/** With one leg, the player hops: this part of the usual ground speed (walking or sprinting)... */
	public static final double ONE_LEG_SPEED_FACTOR = 0.5;
	/** ...with this vertical speed for each hop, relaunched on every landing with a key held (about 0.4 block high, 7 ticks long)... */
	public static final double HOP_VELOCITY = 0.22;
	/** ...and a jump of this part of the usual vertical speed (about 0.8 block high instead of 1.25), never chained. */
	public static final double ONE_LEG_JUMP_FACTOR = 0.8;
	/**
	 * Share of the ground speed vanilla's movement keeps while hopping (mostly in the air, where it accelerates less),
	 * measured the same walking and sprinting: the keys are scaled by {@link #ONE_LEG_SPEED_FACTOR} over it, so that the
	 * hops do go at that part of the speed.
	 */
	public static final double VANILLA_HOP_SPEED_SHARE = 0.876;
	/** Without legs, the player crawls on its arms: top speed with both (1 m/s)... */
	public static final double CRAWL_SPEED = 0.05;
	/** ...or with one. */
	public static final double ONE_ARM_CRAWL_SPEED = 0.025;
	/** The one-armed crawl as a share of the two-armed one (our crawl is paced by an attribute, Crutches). */
	public static final double ONE_ARM_CRAWL_SHARE = ONE_ARM_CRAWL_SPEED / CRAWL_SPEED;
}
