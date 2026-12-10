package com.jaymoskitchen.pw.client.stamina;

import com.jaymoskitchen.KMth;
import net.minecraft.util.Mth;

/**
 * The dodge's motions, keyed by hand: the low dash, the same going backward, and the roll. Each row is a time (ticks) and the
 * body at it; between rows it flows on a Hermite curve, so nothing stops at a key. {@code tools/evade_preview.py} reads these
 * rows as they are, draws them and measures what touches the ground and what runs through what: run it after any change.
 * <p>
 * The body: {@code SPIN}, the whole body tipped forward about the hips (a full turn is the roll); {@code LEAN}, the upper
 * body bent forward at the hips past that; the thighs (- forward) and knees, right then left; the arms (- forward and up),
 * how far out from the sides they're held, and the elbows; the head (+ chin down); {@code HOP}, off the ground (pixels).
 */
public final class EvadeKeys {
	static final int T = 0, SPIN = 1, LEAN = 2, THIGH_R = 3, THIGH_L = 4, KNEE_R = 5, KNEE_L = 6, ARM_R = 7, ARM_L = 8, OUT = 9, ELBOW_R = 10,
		ELBOW_L = 11, HEAD = 12, HOP = 13, SLOTS = 14;

	/** A drop into a deep, low lunge the way you go, held as it slides, then up. */
	static final float[][] DASH = {
		// t, spin, lean, thighR, thighL, kneeR, kneeL, armR, armL, out, elbowR, elbowL, head, hop
		{0.0F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.0F},
		{2.0F, 0.10F, 0.45F, 0.62F, -1.15F, 0.12F, 1.10F, 0.45F, -0.75F, 0.30F, 0.50F, 0.70F, -0.35F, 0.00F},
		{4.0F, 0.12F, 0.55F, 0.74F, -1.32F, 0.10F, 1.30F, 0.55F, -0.85F, 0.35F, 0.55F, 0.80F, -0.45F, 0.00F},
		{8.0F, 0.08F, 0.42F, 0.62F, -1.08F, 0.12F, 1.05F, 0.25F, -0.65F, 0.28F, 0.60F, 0.75F, -0.32F, 0.00F},
		{14.0F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.0F},
	};

	/** The same backward: sat back over the rear leg, the front one out ahead, the guard up, eyes still on the foe. */
	static final float[][] BACK = {
		{0.0F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.0F},
		{2.0F, -0.10F, 0.30F, 0.10F, -0.75F, 0.75F, 0.45F, -0.60F, -0.85F, 0.22F, 0.70F, 0.80F, -0.18F, 0.0F},
		{4.0F, -0.12F, 0.40F, 0.05F, -0.90F, 1.05F, 0.50F, -0.70F, -0.95F, 0.25F, 0.80F, 0.90F, -0.25F, 0.0F},
		{8.0F, -0.06F, 0.30F, 0.05F, -0.65F, 0.80F, 0.45F, -0.50F, -0.70F, 0.20F, 0.65F, 0.75F, -0.18F, 0.0F},
		{14.0F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.0F},
	};

	/** Out of the dash's lunge: a dive onto the hands, over the shoulders with the legs following, onto the feet low, then up. */
	static final float[][] ROLL = {
		{0.0F, 0.12F, 0.50F, 0.68F, -1.22F, 0.12F, 1.18F, -0.30F, -0.90F, 0.28F, 0.40F, 0.55F, -0.30F, 0.00F},
		{1.5F, 0.75F, 0.45F, 0.35F, -0.65F, 0.35F, 0.60F, -2.10F, -2.25F, 0.20F, 0.25F, 0.25F, -0.15F, 1.0F},
		{3.0F, 1.65F, 0.45F, 0.10F, -0.40F, 0.45F, 0.60F, -2.45F, -2.45F, 0.18F, 0.35F, 0.35F, 0.75F, 0.00F},
		{4.5F, 2.65F, 0.95F, -0.75F, -1.10F, 0.95F, 1.05F, -1.85F, -1.85F, 0.30F, 1.00F, 1.00F, 1.15F, 0.00F},
		{6.0F, 3.85F, 0.95F, -1.25F, -1.45F, 1.35F, 1.45F, -1.15F, -1.15F, 0.38F, 0.95F, 0.95F, 1.00F, 0.00F},
		{8.0F, 5.25F, 0.75F, -1.40F, -1.60F, 1.80F, 1.85F, -0.95F, -0.95F, 0.40F, 0.60F, 0.60F, 0.50F, 0.00F},
		{10.0F, 6.33F, 0.65F, -1.05F, -1.55F, 1.85F, 1.75F, -0.75F, -0.90F, 0.35F, 0.40F, 0.45F, -0.10F, 0.0F},
		{12.0F, 6.40F, 0.60F, -0.55F, -1.40F, 1.50F, 1.45F, -0.40F, -0.70F, 0.28F, 0.40F, 0.50F, -0.30F, 0.0F},
		{19.0F, 6.2832F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.00F, 0.0F},
	};

	/** How far round each leg turns out from the hips with its thigh raised, so the thighs go either side of the chest. */
	static final float SPLAY = 0.10F;

	/** Where an arm bends (pixels down it from the shoulder). */
	static final float ELBOW = 4.0F;

	private EvadeKeys() {
	}

	/** {@code keys} at {@code t} ticks (into {@code out}, {@link #SLOTS} long), flowing through the rows; held at either end. */
	static float[] at(float[][] keys, float t, float[] out) {
		int last = keys.length - 1;
		int i = 0;
		while (i < last - 1 && t >= keys[i + 1][T]) {
			i++;
		}
		float[] a = keys[i], b = keys[i + 1];
		float span = b[T] - a[T];
		float u = com.jaymoskitchen.KMth.clamp((t - a[T]) / span, 0.0F, 1.0F);
		float u2 = u * u, u3 = u2 * u;
		for (int s = SPIN; s < SLOTS; s++) {
			float ma = i == 0 ? 0.0F : slope(keys, i, s) * span;
			float mb = i + 1 == last ? 0.0F : slope(keys, i + 1, s) * span;
			out[s] = (2.0F * u3 - 3.0F * u2 + 1.0F) * a[s] + (u3 - 2.0F * u2 + u) * ma + (3.0F * u2 - 2.0F * u3) * b[s] + (u3 - u2) * mb;
		}
		return out;
	}

	private static float slope(float[][] keys, int i, int s) {
		return (keys[i + 1][s] - keys[i - 1][s]) / (keys[i + 1][T] - keys[i - 1][T]);
	}

	/** How low the posed body reaches (model pixels down; 24 is the feet standing): every box's corners, as tools/evade_preview.py. */
	static float lowest(float[] f, float body, float limbs) {
		float spin = f[SPIN] * body, lean = f[LEAN] * body;
		float low = box(spin, lean, 0.0F, 0.0F, 0.0F, -2.0F, 2.0F, 0.0F, 12.0F, 0.0F, 0.0F, 0.0F);
		low = Math.max(low, box(spin, lean, f[HEAD] * limbs, 0.0F, 0.0F, -4.0F, 4.0F, -8.0F, 0.0F, 0.0F, 0.0F, 0.0F));
		for (int side = 0; side < 2; side++) {
			float arm = f[ARM_R + side] * limbs, elbow = -f[ELBOW_R + side] * limbs, out = f[OUT] * limbs;
			low = Math.max(low, box(spin, lean, arm, out, 2.0F, -2.0F, 2.0F, -2.0F, ELBOW, 0.0F, elbow, 2.0F));
			low = Math.max(low, box(spin, lean, arm, out, 2.0F, -2.0F, 2.0F, ELBOW, 10.0F, ELBOW, elbow, 2.0F));
			float thigh = f[THIGH_R + side] * limbs, knee = f[KNEE_R + side] * limbs;
			float splay = SPLAY * com.jaymoskitchen.KMth.clamp(-thigh, 0.0F, 1.0F);
			low = Math.max(low, box(spin, 0.0F, thigh, splay, 12.0F, -2.0F, 2.0F, 0.0F, 6.0F, 0.0F, knee, 2.0F));
			low = Math.max(low, box(spin, 0.0F, thigh, splay, 12.0F, -2.0F, 2.0F, 6.0F, 12.0F, 6.0F, knee, 2.0F));
		}
		return low;
	}

	/**
	 * The lowest corner of one box: from {@code y0} to {@code y1} down its part, {@code z0} to {@code z1} deep, {@code half}
	 * wide each side; its lower half bent by {@code bend} at {@code joint} (0: not); turned {@code x} and tipped out
	 * {@code out} at its pivot ({@code py} down); bent {@code lean} at the hips, and the whole {@code spin} about them.
	 */
	private static float box(float spin, float lean, float x, float out, float py, float z0, float z1, float y0, float y1, float joint, float bend,
		float half) {
		float low = Float.NEGATIVE_INFINITY;
		for (int i = 0; i < 8; i++) {
			float y = (i & 1) == 0 ? y0 : y1, z = (i & 2) == 0 ? z0 : z1, w = (i & 4) == 0 ? -half : half;
			if (joint > 0.0F && bend != 0.0F) {
				float d = y - joint;
				float ny = joint + d * Mth.cos(bend) - z * Mth.sin(bend);
				z = d * Mth.sin(bend) + z * Mth.cos(bend);
				y = ny;
			}
			float ty = y * Mth.cos(x) - z * Mth.sin(x), tz = y * Mth.sin(x) + z * Mth.cos(x);
			// (tipped out sideways: only its height matters here)
			ty = ty * Mth.cos(out) + w * Mth.sin(out);
			float hy = ty + py - 12.0F;
			float ly = hy * Mth.cos(lean) - tz * Mth.sin(lean), lz = hy * Mth.sin(lean) + tz * Mth.cos(lean);
			low = Math.max(low, 12.0F + ly * Mth.cos(spin) - lz * Mth.sin(spin));
		}
		return low;
	}
}
