package com.jaymospowers.client.power.nanite.voxel;

import com.jaymospowers.power.nanite.form.Looks;

/**
 * How the suit's flat pieces sit on you, by the style of its plates (Looks.SLEEK, HEAVY, SCALES, SYMBIOTE; the layered plates
 * are the Rig's own). Each keeps its own share of the puff the game gives armor (Sleek and Symbiote lie close over you,
 * Scales a little proud, Heavy stands out in thick plates), and has its own silhouette (see shape): Heavy's sleeves flare
 * into broad pauldrons at the shoulder, Scales lie in overlapping rows, a Symbiote's faces swell out a little toward their
 * middles, rounded, like muscle under a skin, and Sleek stays smooth and close.
 */
public final class SuitFit {
	private SuitFit() {
	}

	/** How much of the game's puff a piece keeps (1: all of it). */
	public static float press(final int style) {
		return switch (style) {
			case Looks.HEAVY -> 0.6F;
			case Looks.SCALES -> 0.3F;
			case Looks.SYMBIOTE -> 0.1F;
			default -> 0.15F;
		};
	}

	/** Heavy: how far down the sleeve (pixels) its pauldron reaches, how much it flares, how far it stands out and rises. */
	private static final float PAULDRON_DEPTH = 5.0F;
	private static final float PAULDRON_FLARE = 0.4F;
	private static final float PAULDRON_OUT = 0.6F;
	private static final float PAULDRON_RISE = 0.5F;
	/** Scales: how tall a row is (pixels), and how far its lower edge stands proud of the next. */
	private static final float SCALE_ROW = 2.0F;
	private static final float SCALE_LIFT = 0.35F;
	/** Symbiote: how far the middle of each face swells out, as a share of the face's half width, and at most (pixels). */
	private static final float SWELL = 0.2F;
	private static final float SWELL_MOST = 0.75F;

	/**
	 * Where a worn piece's cube goes in this style, and how big it is: {@code out} gets its middle (x, y, z, in the
	 * part's pixels), how much to stretch its size on each axis, and (as a number) which more of its sides to draw (the
	 * sides a swelling face's step shows, see the Symbiote).
	 *
	 * @param arm which sleeve this is on: -1 the right (its outside is toward -x), 1 the left, 0 not a sleeve
	 * @param box the piece's box: its middle (x, y, z) and half sizes (pixels)
	 */
	static void shape(final int style, final int arm, final float[] box, final float[] data, final int o, final float[] out) {
		float cx = data[o];
		float cy = data[o + 1];
		float cz = data[o + 2];
		float sx = 1.0F;
		float sy = 1.0F;
		float sz = 1.0F;
		int sides = 0;
		switch (style) {
			case Looks.HEAVY -> {
				if (arm != 0) {
					// a pauldron: the top of the sleeve flares out round the shoulder, a little higher and further out
					final float top = box[1] - box[4];
					final float t = 1.0F - Math.clamp((cy - top) / PAULDRON_DEPTH, 0.0F, 1.0F);
					if (t > 0.0F) {
						final float flare = 1.0F + PAULDRON_FLARE * t * t;
						cx = box[0] + (cx - box[0]) * flare + arm * PAULDRON_OUT * t;
						cz = box[2] + (cz - box[2]) * flare;
						cy -= PAULDRON_RISE * t;
						sx = flare;
						sz = flare;
					}
				}
			}
			case Looks.SCALES -> {
				// each row's lower edge stands a little proud, over the top of the row below, like scales
				final float row = (cy - (box[1] - box[4])) / SCALE_ROW;
				final float lift = SCALE_LIFT * (row - (float) Math.floor(row));
				cx += data[o + VoxelCube.OUTWARD] * lift;
				cz += data[o + VoxelCube.OUTWARD + 2] * lift;
			}
			case Looks.SYMBIOTE -> {
				// smooth and rounded: each face swells out toward its middle, like muscle under a skin, and its edges stay
				// where they are, on you (rounded off instead, you'd show through at the corners). A cube that swells out past the one beside it shows that side too, so the steps stay closed.
				for (int a = 0; a < 3; a++) {
					final float outward = data[o + VoxelCube.OUTWARD + a];
					if (Math.abs(outward) < 0.9F || a == 1 && outward < 0.0F) {
						continue; // (an edge, a corner or an underside: as it was)
					}
					float across = 1.0F;
					float faceHalf = Float.MAX_VALUE;
					int steps = 0;
					for (int b = 0; b < 3; b++) {
						if (b == a) {
							continue;
						}
						final float room = box[3 + b] - data[o + VoxelCube.HALF + b];
						final float u = room > 1.0E-3F ? Math.min(1.0F, Math.abs(data[o + b] - box[b]) / room) : 1.0F;
						across *= 1.0F - u * u;
						faceHalf = Math.min(faceHalf, box[3 + b]);
						if (u > 0.05F) {
							steps |= 1 << (b * 2 + (data[o + b] > box[b] ? 1 : 0));
						}
					}
					final float swell = Math.min(SWELL_MOST, SWELL * faceHalf) * across;
					final float half = data[o + VoxelCube.HALF + a];
					if (swell > 0.01F && half > 1.0E-3F) {
						final float stretch = (half + swell * 0.5F) / half;
						final float shift = Math.signum(outward) * swell * 0.5F;
						if (a == 0) {
							cx += shift;
							sx = stretch;
						} else if (a == 1) {
							cy += shift;
							sy = stretch;
						} else {
							cz += shift;
							sz = stretch;
						}
						sides |= steps;
					}
				}
			}
			default -> {
			}
		}
		out[0] = cx;
		out[1] = cy;
		out[2] = cz;
		out[3] = sx;
		out[4] = sy;
		out[5] = sz;
		out[6] = sides;
	}
}
