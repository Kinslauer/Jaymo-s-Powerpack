/*
 * Ported from Limb by Limb (https://github.com/sh4de0/limb-by-limb, 0.2.0), limb/HandicapTuning.java.
 * Copyright (C) 2026 sh4de0 and the Limb by Limb contributors. LGPL-3.0-only (LICENSE_limb_by_limb).
 * Changed: our package; only what a mob's handicaps use (players never lose parts in Kitchen alone; in Reason, Jaymo's
 * Powers moves them), plus the drawn hop of a one-legged mob.
 */
package com.jaymoskitchen.handicap;

/** Settings of what missing legs (and, without legs, arms) change in a mob's movement ({@link Handicaps}). */
public final class HandicapTuning {

	private HandicapTuning() {
	}

	/** With one leg: this part of the usual speed... */
	public static final double ONE_LEG_SPEED_FACTOR = 0.5;
	/** ...and a jump of this part of the usual one, never higher. */
	public static final double ONE_LEG_JUMP_FACTOR = 0.8;
	/** Without legs, a crawl on the arms: its top speed with both (1 m/s, blocks a tick)... */
	public static final double CRAWL_SPEED = 0.05;
	/** ...or with one. */
	public static final double ONE_ARM_CRAWL_SPEED = 0.025;
	/**
	 * A player's walking speed: a mob without legs crawls at its speed times the crawl's share of this (about a quarter on
	 * both arms), the way a player crawls at a quarter of their walk.
	 */
	public static final double WALK_SPEED = 0.2159;
}
