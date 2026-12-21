/*
 * Ported from Limb by Limb (https://github.com/sh4de0/limb-by-limb), client/gore/GoreTuning.java (the torn ends' part).
 * Copyright (C) 2026 sh4de0 and the Limb by Limb contributors.
 * Licensed under the GNU Lesser General Public License, version 3 only (LGPL-3.0-only); see LICENSE_limb_by_limb.
 * Changed here: only the torn ends' settings, and a blade's clean cut beside the tear.
 */
package com.jaymoskitchen.client.gore.torn;

/** The geometry of the torn ends ({@link TornMesh}), in model pixels. */
final class TornTuning {
	private TornTuning() {
	}

	// --- A tear ---

	/** How far the skin's torn edge strays from the tear's height, up or down. */
	static final float SKIN_JAG = 1.0F;
	/** Flaps of skin hanging past the edge: how many at most, and how far past. */
	static final int SKIN_FLAPS = 3;
	static final float FLAP_MIN = 1.0F, FLAP_MAX = 2.0F;
	/** Band of raw skin along the torn edge. */
	static final float WOUND_EDGE = 0.5F;
	/** How far the cloth's edge strays from the skin's (it tears elsewhere). */
	static final float SLEEVE_JAG = 1.25F;
	/** Flesh bulges past the skin's edge by up to this much, and its bundles (a few, a pixel across) even further. */
	static final float FLESH_BULGE = 1.0F;
	static final int MUSCLE_BUNDLES = 4;
	static final float BUNDLE_EXTRA = 0.75F;
	/** The bone: its side (an arm's is thinner), and how far it sticks out past the skin's edge. */
	static final float BONE_SIDE_ARM = 1.0F, BONE_SIDE_LEG = 1.5F;
	static final float BONE_OUT_MIN = 1.75F, BONE_OUT_MAX = 2.5F;
	/** Strands of sinew hanging out (at most), and how far past the flesh. */
	static final int SINEWS = 3;
	static final float SINEW_OUT_MIN = 0.75F, SINEW_OUT_MAX = 1.75F;
	/** Lumps of flesh stuck on the edge (at most), overhanging it. */
	static final int CHUNKS = 4;
	static final float CHUNK_MIN = 0.75F, CHUNK_MAX = 1.25F;

	// --- A blade's cut ---

	/** A blade's cut: the raw band along the skin's edge, how far the flesh stands proud of the skin, and the cut bone. */
	static final float CLEAN_EDGE = 0.25F, CLEAN_FLESH = 0.25F, CLEAN_BONE = 0.25F;

	// --- The neck ---

	/** The neck: 4 pixels across at most, in the middle of the torso's top. */
	static final float NECK_WIDTH = 4.0F;
	/** How high the collar of neck left on the torso stands (its ragged edge strays half as much as a limb's). */
	static final float NECK_STUMP = 1.5F, NECK_JAG = 0.5F;
	/** The hole the spine left in the collar has its floor this high: above the torso's outer layer, which would hide it. */
	static final float NECK_HOLE_FLOOR = 0.35F;
	/** Under a head, the neck starts this far inside the head and hangs this far below it; the spine's socket is this deep. */
	static final float NECK_INSIDE = 0.5F, NECK_HANG = 1.5F, NECK_SOCKET = 0.5F;
}
