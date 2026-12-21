/*
 * Ported from Limb by Limb (https://github.com/sh4de0/limb-by-limb), client/gore/SpineTuning.java and the spine's part of
 * limb/LimbTuning.java.
 * Copyright (C) 2026 sh4de0 and the Limb by Limb contributors.
 * Licensed under the GNU Lesser General Public License, version 3 only (LGPL-3.0-only); see LICENSE_limb_by_limb.
 * Changed here: the grabber's hand-off dropped (our heads fly off on their own), with how long a spine is followed unseen,
 * how many are simulated at once and when one has settled.
 */
package com.jaymoskitchen.client.gore.torn;

/**
 * Every setting of the spine a torn-off head pulls out ({@link Spine}, {@link Spines}): its size, its physics, its blood
 * and sounds, and what it costs. Sizes in model pixels, distances in blocks, accelerations in blocks per tick per tick,
 * angles in radians, times in ticks.
 */
final class SpineTuning {
	private SpineTuning() {
	}

	// --- Its size ---

	/** Vertebrae from the skull down to the pelvis, and the distance from one to the next. */
	static final int VERTEBRAE = 12;
	static final float PITCH = 1.15F;
	/** The spine runs this far towards the back from the middle of the neck. */
	static final float DEPTH = 0.5F;

	// --- Physics (each vertebra a link of a chain, held at the skull) ---

	/** A little lighter than the falling limbs: it swings rather than drops. */
	static final double GRAVITY = 0.03;
	/** Speed kept per tick in the air. */
	static final double DAMPING = 0.95;
	/** Passes over the links each tick: more, the stiffer and truer the chain. */
	static final int ITERATIONS = 10;
	/** Furthest one vertebra turns from the next (radians): it bends, but never folds onto itself. */
	static final float MAX_BEND = 0.25F;
	/** Share of the way back to straight each vertebra goes per tick: a spine, not a rope, yet it sags under its weight. */
	static final float STIFFNESS = 0.25F;
	/** Fastest a vertebra moves (blocks per tick). */
	static final double MAX_SPEED = 0.6;
	/** While it comes out, the spine out of the body is this share of the way from the skull to the hole: never pulled taut. */
	static final float SLACK = 0.92F;
	/** A spine not all out of the body this long after it started coming out (ticks) comes out the rest of the way at once. */
	static final int PULL_TICKS = 12;
	/** On the ground, the share of a vertebra's sliding kept per tick. */
	static final double GROUND_FRICTION = 0.5;
	/** A vertebra on the ground pushed less than this in a tick (blocks) does not slide at all. */
	static final double STATIC_SLIP = 0.015;
	/** A vertebra this close above its rest height (model pixels) still touches what it lies on. */
	static final float CONTACT_MARGIN = 0.25F;
	/** A vertebra rests this far above what it lies on (model pixels: half its thickness). */
	static final float REST_HEIGHT = 0.75F;
	/** The first vertebrae follow the skull exactly between ticks, the next less and less: this many. */
	static final int ROOT_FOLLOW = 3;

	// --- Blood and sounds ---

	/** Chance per tick of a drop from the spine's torn end, for this long after it came out (blood on, a body that bleeds). */
	static final float DRIP_CHANCE = 0.35F;
	static final int DRIP_TICKS = 160;
	/** Each vertebra coming out of the body cracks. */
	static final float POP_VOLUME = 0.7F;

	// --- What it costs ---

	/** Spines simulated at once, at most: past it the oldest are left lying as they are. */
	static final int MAX_SIMULATED = 8;
	/** A spine that moved less than this in a tick (blocks), its skull still, this many ticks running, has settled and rests. */
	static final double SETTLED_MOTION = 0.002;
	static final int SETTLED_TICKS = 20;
	/** A spine whose head hasn't been drawn for this long is simulated no more; for this long, it is forgotten. */
	static final int UNSEEN_TICKS = 2, FORGOTTEN_TICKS = 200;
	/** Unseen a while and its head this far from where it was last seen (blocks): it hangs straight again from where the head is. */
	static final double LOST_JUMP = 1.0;
	/** A head drawn this far from its entity (blocks) is drawn by another pass than the world's (a shadow's): its spine isn't. */
	static final double FOREIGN_PASS = 3.0;
}
