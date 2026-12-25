package com.jaymospowers.client.fight;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import net.minecraft.util.Mth;

/**
 * The dodge's motions, written by {@code tools/gen_fight_clips.py} (change them there): each row is a time (ticks) and the
 * body at it; between rows it flows on a Hermite curve, so nothing stops at a key. {@code tools/evade_preview.py} reads the
 * same file, draws the rows and measures what touches the ground and what runs through what: run it after any change.
 * <p>
 * The body: {@code SPIN}, the whole body tipped forward about the hips (a full turn is the roll); {@code LEAN}, the upper
 * body bent forward at the hips past that; the thighs (- forward) and knees, right then left; the arms (- forward and up),
 * how far out from the sides they're held, and the elbows; the head (+ chin down); {@code HOP}, off the ground (pixels).
 */
public final class EvadeKeys {
	static final int T = 0, SPIN = 1, LEAN = 2, THIGH_R = 3, THIGH_L = 4, KNEE_R = 5, KNEE_L = 6, ARM_R = 7, ARM_L = 8, OUT = 9, ELBOW_R = 10,
		ELBOW_L = 11, HEAD = 12, HOP = 13, SLOTS = 14;

	/** The clips, from {@code tools/gen_fight_clips.py}: the low step ahead, the same going back, the roll, and the dash in the air. */
	static final float[][] STEP, BACK, ROLL, AIR;
	/** The upright step's numbers, for a step to the side or back ({@link EvadePose#lunge}): lean, stance, arms up, arms out, its share in and out. */
	static final float[] LUNGE;

	static {
		Map<String, float[][]> clips = load();
		STEP = clips.get("step");
		BACK = clips.get("back");
		ROLL = clips.get("roll");
		AIR = clips.get("air");
		LUNGE = clips.get("lunge")[0];
	}

	private static Map<String, float[][]> load() {
		String file = "/assets/jaymospowers/fight/clips/evade.json";
		try (InputStream in = EvadeKeys.class.getResourceAsStream(file); Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
			return new Gson().fromJson(reader, new TypeToken<Map<String, float[][]>>() { }.getType());
		} catch (IOException e) {
			throw new UncheckedIOException("Couldn't read " + file, e);
		}
	}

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
		float u = Mth.clamp((t - a[T]) / span, 0.0F, 1.0F);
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
			float splay = SPLAY * Mth.clamp(-thigh, 0.0F, 1.0F);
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
