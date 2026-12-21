/*
 * Ported from Limb by Limb (https://github.com/sh4de0/limb-by-limb), client/gore/GoreTuning.java (the tear's, the bleeding's
 * and the blood run's parts).
 * Copyright (C) 2026 sh4de0 and the Limb by Limb contributors.
 * Licensed under the GNU Lesser General Public License, version 3 only (LGPL-3.0-only); see LICENSE_limb_by_limb.
 * Changed here: fewer drops and bits (the pack's blood is toned down), caps for the low setting, and the heartbeat's clock
 * kept by the server (com.jaymoskitchen.blood.Tear) instead of on the client.
 */
package com.jaymoskitchen.client.gore.blood;

/** Every number of what a client shows when a part is torn off ({@link TearEffects}, {@link Heartbeat}, {@link FleshBits}, {@link BloodRun}). */
final class TearTuning {
	private TearTuning() {
	}

	// --- The body's jolt (Jolt) ---

	/** Lean away from the wound, then sway back (degrees, a damped swing). */
	static final float JOLT_ROLL_DEGREES = 16.0F, JOLT_PITCH_DEGREES = 7.0F;
	static final float JOLT_DAMPING_TICKS = 4.0F, JOLT_PERIOD_TICKS = 9.0F;
	static final int JOLT_TICKS = 16;
	/** Height of the body's pivot for the jolt, as a share of its height (a man's hips). */
	static final float JOLT_PIVOT_SHARE = 0.39F;
	/** At most this many bodies jolting at once (the oldest goes first). */
	static final int MOST_JOLTS = 16;

	// --- Bits of flesh (FleshBits) ---

	/** Bits of flesh out of the tear (fewer on the lighter setting), how fast, spread round the way the wound opens (radians). */
	static final int BURST_BITS = 4, BURST_BITS_REDUCED = 2;
	static final double BIT_SPEED_MIN = 0.08, BIT_SPEED_MAX = 0.29, BURST_CONE = 0.9;
	/** A bit's size (blocks, a cube). */
	static final float BIT_MIN = 0.05F, BIT_MAX = 0.08F;
	/** At most this many bits about at once (fewer on the lighter setting): the oldest go first. */
	static final int MOST_BITS = 48, MOST_BITS_REDUCED = 16;
	/** How long a bit lies, then how long it takes to fade (seconds). */
	static final int BIT_SECONDS = 40, BIT_FADE_SECONDS = 8;
	/** A bit bounces this much off what it hits, and has stopped below this speed (blocks a tick). */
	static final double BIT_BOUNCE = 0.3, BIT_REST_SPEED = 0.05;
	/** A bit still moving after this long is dropped. */
	static final int BIT_LIFE = 160;
	/** How often a bit lying still checks the block under it is there (ticks), and how far below its bottom it looks. */
	static final int SUPPORT_CHECK_TICKS = 4;
	static final double FALLEN_OFF = 0.02;
	/** The small stain a bit leaves where it comes to rest: this many times its size across. */
	static final float BIT_STAIN = 1.6F;
	/** Bits are drawn only this close to the camera (blocks). */
	static final double DRAW_DISTANCE = 48.0;

	// --- Drops and the heartbeat (Heartbeat) ---

	static final double DROP_GRAVITY = 0.045, DROP_DRAG = 0.985;
	/** Drops of each beat at full strength, how fast (blocks a tick), how scattered round the wound's way (radians). */
	static final int SPURT_DROPS = 8;
	static final double SPURT_SPEED = 0.22, SPURT_CONE = 0.35;
	/** After the last beat it drips, slower and slower, for this long; at first this likely a tick. */
	static final int DRIP_TICKS = 200;
	static final float DRIP_CHANCE = 0.5F;
	/** The size of a spurt's drop and a drip's, as Kitchen's drops take it. */
	static final float DROP_MIN = 0.5F, DROP_MAX = 0.9F;
	/** At most this many stumps bleeding at once (the oldest goes first). */
	static final int MOST_BLEEDS = 32;

	// --- The run down the side under a torn arm (BloodRun, model pixels) ---

	/** Off the skin by (over a jacket), wide, and long once it has run its length; how long that takes (ticks). */
	static final float RUN_LIFT = 0.3F, RUN_WIDTH = 3.5F, RUN_LENGTH = 6.5F;
	static final int RUN_GROW_TICKS = 60;
	/** Once the stump stops bleeding, the run fades over this long (ticks). */
	static final int RUN_FADE_TICKS = 40;
}
