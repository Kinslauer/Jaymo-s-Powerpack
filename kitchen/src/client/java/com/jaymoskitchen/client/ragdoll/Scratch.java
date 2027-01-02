package com.jaymoskitchen.client.ragdoll;

import java.util.Arrays;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * What the drawing of bodies works things out on, used over and over: a body is drawn once for itself and once for each thing it
 * wears, every frame, and nothing should be made anew for that. Whoever starts ({@link #open}) has the use of all that's handed
 * out until they're done ({@link #close}), also by what they call, which may open it again for itself. With nobody in it
 * everything handed out is simply new, so a method that gives back such a thing may be called from anywhere.
 * <p>
 * Nothing handed out may be kept past the {@link #close}. Only for the thread that draws.
 */
final class Scratch {
	private static Vector3f[] vecs = new Vector3f[0];
	private static Quaternionf[] turns = new Quaternionf[0];
	private static Matrix4f[] mats = new Matrix4f[0];
	/** By their length, as many as have been asked for. */
	private static final float[][][] FLOATS = new float[48][0][];
	private static final int[] FLOATS_OUT = new int[FLOATS.length];
	private static final Quaternionf[][] FIVES = new Quaternionf[16][5];
	private static int vecsOut, turnsOut, matsOut, fivesOut;

	/** What was handed out when each one that's in it came. */
	private static int[][] marks = new int[0][];
	private static int depth;

	private Scratch() {
	}

	/** Gives what {@link #close} is to be told. */
	static int open() {
		if (depth == marks.length) {
			marks = Arrays.copyOf(marks, depth + 4);
			for (int i = depth; i < marks.length; i++) {
				marks[i] = new int[4 + FLOATS.length];
			}
		}
		int[] mark = marks[depth];
		mark[0] = vecsOut;
		mark[1] = turnsOut;
		mark[2] = matsOut;
		mark[3] = fivesOut;
		System.arraycopy(FLOATS_OUT, 0, mark, 4, FLOATS_OUT.length);
		return depth++;
	}

	static void close(int opened) {
		depth = opened;
		int[] mark = marks[opened];
		vecsOut = mark[0];
		turnsOut = mark[1];
		matsOut = mark[2];
		fivesOut = mark[3];
		System.arraycopy(mark, 4, FLOATS_OUT, 0, FLOATS_OUT.length);
	}

	static Vector3f vec() {
		return next().zero();
	}

	static Vector3f vec(float x, float y, float z) {
		return next().set(x, y, z);
	}

	static Vector3f vec(Vector3f from) {
		return next().set(from);
	}

	private static Vector3f next() {
		if (depth == 0) {
			return new Vector3f();
		}
		if (vecsOut == vecs.length) {
			vecs = Arrays.copyOf(vecs, vecsOut + 32);
			for (int i = vecsOut; i < vecs.length; i++) {
				vecs[i] = new Vector3f();
			}
		}
		return vecs[vecsOut++];
	}

	static Quaternionf turn() {
		if (depth == 0) {
			return new Quaternionf();
		}
		if (turnsOut == turns.length) {
			turns = Arrays.copyOf(turns, turnsOut + 32);
			for (int i = turnsOut; i < turns.length; i++) {
				turns[i] = new Quaternionf();
			}
		}
		return turns[turnsOut++].identity();
	}

	static Quaternionf turn(Quaternionf from) {
		return turn().set(from);
	}

	static Quaternionf turn(float x, float y, float z, float w) {
		return turn().set(x, y, z, w);
	}

	static Matrix4f mat() {
		if (depth == 0) {
			return new Matrix4f();
		}
		if (matsOut == mats.length) {
			mats = Arrays.copyOf(mats, matsOut + 8);
			for (int i = matsOut; i < mats.length; i++) {
				mats[i] = new Matrix4f();
			}
		}
		return mats[matsOut++].identity();
	}

	static Matrix4f mat(Matrix4f from) {
		return mat().set(from);
	}

	/** {@code length} zeros. */
	static float[] floats(int length) {
		if (depth == 0 || length >= FLOATS.length) {
			return new float[length];
		}
		int out = FLOATS_OUT[length]++;
		float[][] known = FLOATS[length];
		if (out == known.length) {
			FLOATS[length] = known = Arrays.copyOf(known, out + 4);
			for (int i = out; i < known.length; i++) {
				known[i] = new float[length];
			}
		}
		Arrays.fill(known[out], 0.0F);
		return known[out];
	}

	/** Room for the turns of a head and four limbs, nothing in it yet. */
	static Quaternionf[] five() {
		if (depth == 0 || fivesOut == FIVES.length) {
			return new Quaternionf[5];
		}
		Quaternionf[] five = FIVES[fivesOut++];
		Arrays.fill(five, null);
		return five;
	}
}
