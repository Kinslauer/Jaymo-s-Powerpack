package com.jaymoskingdoms.client.wings;

import com.jaymoskingdoms.client.dragons.GrownWings.Hold;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.util.Mth;

/** How the smaller winged creatures move their wings: opening and shutting, beating, and a stretch now and then while they stand. */
public final class WingMoves {
	/** On their feet, each stretches its wings once in about this long (ticks), for so long, this far open. */
	private static final int STRETCH_EVERY = 1100, STRETCH = 56;
	private static final float STRETCH_OPEN = 0.72F;
	/** How far a feather bends up at its tip in the air. */
	public static final double LIFT = 0.10;

	private WingMoves() {
	}

	/** Shut, its back risen {@code breath} of a breath (-1 to 1). */
	public static Hold shut(double breath) {
		return new Hold(0.0, 0.0, 0.0, breath, 0.0, null, LIFT);
	}

	/** How far through its beat it is at {@code age}, each one {@code beat} seconds (radians). */
	public static double phase(float age, double beat, int id) {
		return (age / 20.0 / beat + id * 0.37) % 1.0 * Mth.TWO_PI;
	}

	/** How far it's stretching its wings just now, standing with them shut (0 mostly): each in its own time. */
	public static float stretch(int id, float age) {
		float at = (age + Math.floorMod(id * 7919, STRETCH_EVERY)) % STRETCH_EVERY;
		return at >= STRETCH ? 0.0F : STRETCH_OPEN * smooth(at / 16.0F) * (1.0F - smooth((at - STRETCH + 20.0F) / 20.0F));
	}

	public static float smooth(float x) {
		float t = Mth.clamp(x, 0.0F, 1.0F);
		return t * t * (3.0F - 2.0F * t);
	}

	/** Partway between two ways of holding an arm. */
	public static double[] arm(double[] a, double[] b, double t) {
		double[] out = new double[a.length];
		for (int i = 0; i < a.length; i++) {
			out[i] = Mth.lerp(t, a[i], b[i]);
		}
		return out;
	}

	/** Something eased from frame to frame for each of them: how far its wings are open, say. */
	public static final class Ease {
		/** Not seen for this long (ticks), it starts afresh where it's wanted. */
		private static final float FORGET = 40.0F;
		private final Int2ObjectOpenHashMap<float[]> seen = new Int2ObjectOpenHashMap<>();

		/** {@code id}'s, moved toward {@code want} (0-1): all the way up takes {@code up} ticks, all the way down {@code down}. */
		public float to(int id, float age, float want, float up, float down) {
			return to(id, age, want, up, down, want);
		}

		/** The same, starting from {@code first} when it's first seen. */
		public float to(int id, float age, float want, float up, float down, float first) {
			float[] at = this.seen.get(id);
			if (at == null || age < at[1] || age - at[1] > FORGET) {
				if (this.seen.size() > 512) {
					this.seen.clear();
				}
				this.seen.put(id, new float[] {first, age});
				return first;
			}
			float ticks = age - at[1];
			at[1] = age;
			at[0] = at[0] < want ? Math.min(want, at[0] + ticks / up) : Math.max(want, at[0] - ticks / down);
			return at[0];
		}
	}

	/** A beat that quickens and slows without a jump, for each of them. */
	public static final class Beat {
		private final Int2ObjectOpenHashMap<double[]> seen = new Int2ObjectOpenHashMap<>();

		/** {@code id}'s place in its beat now (radians), going {@code rate} on a tick. */
		public double at(int id, float age, double rate) {
			double[] at = this.seen.get(id);
			if (at == null || age < at[1]) {
				if (this.seen.size() > 512) {
					this.seen.clear();
				}
				this.seen.put(id, at = new double[] {id * 2.3 % Mth.TWO_PI, age});
			}
			at[0] = (at[0] + Math.min(age - at[1], 10.0) * rate) % Mth.TWO_PI;
			at[1] = age;
			return at[0];
		}
	}
}
