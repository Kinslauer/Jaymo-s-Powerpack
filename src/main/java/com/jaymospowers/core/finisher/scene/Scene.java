package com.jaymospowers.core.finisher.scene;

import java.util.ArrayList;
import java.util.List;

/**
 * An execution two bodies act out together: where each one is and how it holds itself, tick by tick, on a stage laid where
 * the executioner stood with the other ahead of them. Plain numbers and nothing of the game's, so the client draws it, the
 * server knows where the body ends up, and {@code tools/scene_preview.py} can draw it without the game.
 * <p>
 * Each {@link Actor} is a run of keys. Between two keys every channel runs on one smooth curve that never overshoots a key
 * ({@link Actor#sample}), so a leap through four keys is one leap, not four stops.
 */
public final class Scene {
	// ---- the channels of a key

	/** Where the feet would be, upright: blocks ahead of the executioner's mark, up off the floor, to the right. */
	public static final int AHEAD = 0, UP = 1, SIDE = 2;
	/**
	 * Shares of what the stage measured: of the height the scene begins at over the floor (added to UP), of the way back to
	 * the wall behind, of the clear way on past the foe (both added to AHEAD).
	 */
	public static final int AIR = 3, BACK = 4, FAR = 5;
	/** The whole body about its middle (degrees): turned right, tipped forward, tipped to its right; then how far it's swung round the mark. */
	public static final int TURN = 6, FLIP = 7, ROLL = 8, ORBIT = 9;
	/** The upper body at the hips (degrees): bent forward, turned right. */
	public static final int BEND = 10, TWIST = 11;
	/** Each arm (degrees): raised ahead is negative, as the game has it; out to its own side; turned in across the chest. */
	public static final int RAX = 12, RAO = 13, RAI = 14, LAX = 15, LAO = 16, LAI = 17;
	/** Each leg (degrees): ahead is negative; out to its own side; the knee's bend. */
	public static final int RLX = 18, RLO = 19, RK = 20, LLX = 21, LLO = 22, LK = 23;
	/** The head (degrees): down is positive. */
	public static final int HEAD = 24;
	/** The share of how far down it goes past the stage's own floor (off a ledge, down a shaft) taken off UP. */
	public static final int DROP = 25;
	public static final int CHANNELS = 26;

	/** The middle of a standing body (blocks): flips and rolls turn about it. */
	public static final float MIDDLE = 0.9F;
	/** How far under their feet's own height someone lies flat (their middle a hand's breadth off the floor). */
	public static final float LYING = -0.76F;
	/** A thigh, hip to knee, and hip to sole: what the body sinks by as the knees bend under it. */
	static final float LEG = 0.75F;

	/** A web line out between two ticks: {@code hands} 1 the right, 2 the left, 3 both; {@code up} to the ceiling, else to the foe. */
	public record Line(float from, float to, int hands, boolean up) {
	}

	public final String name;
	public final int length, kill;
	public final Actor me = new Actor(), foe = new Actor();
	/** A second one doing it with them, faced the way {@link #me} is ({@code TogetherScenes}); no keys: there's nobody else in it. */
	public final Actor mate = new Actor();
	/**
	 * What the foe's own body turns about, off its feet (blocks): a person's middle, or for one of another shape
	 * {@link #HALF} (half its own height, whatever it is) or 0 (its feet: a big one going over).
	 */
	public float pivot = MIDDLE;
	public static final float HALF = -1.0F;
	public final List<Line> lines = new ArrayList<>();
	/** How far the body ends lying: face up, and which way its head points (degrees right of straight ahead). */
	public boolean faceUp = true;
	public float headWay;
	/** The body ends up off the ground (stuck to a wall, hung from a ceiling), held there as the last key has it. */
	public boolean held;

	Scene(String name, int length, int kill) {
		this.name = name;
		this.length = length;
		this.kill = kill;
		// (a foe starts a pace off, turned to face you: its own turns are on top of that)
		this.foe.now[AHEAD] = 1.3F;
	}

	Scene line(float from, float to, int hands) {
		this.lines.add(new Line(from, to, hands, false));
		return this;
	}

	Scene lineUp(float from, float to, int hands) {
		this.lines.add(new Line(from, to, hands, true));
		return this;
	}

	/** How it ends on the floor: {@code faceUp} or down, the head pointing {@code headWay} degrees right of straight ahead. */
	Scene ends(boolean faceUp, float headWay) {
		this.faceUp = faceUp;
		this.headWay = headWay;
		return this;
	}

	/** It ends off the ground, held just as it is then. */
	Scene holds() {
		this.held = true;
		return this;
	}

	/** The foe isn't a person's shape: turned about {@code pivot}, its limbs its own. */
	Scene wild(float pivot) {
		this.pivot = pivot;
		return this;
	}

	/** Whether the foe isn't a person's shape. */
	public boolean wild() {
		return this.pivot != MIDDLE;
	}

	/** One body's keys. Each new key starts as a copy of the last, so a key says only what changes. */
	public static final class Actor {
		private final List<float[]> keys = new ArrayList<>();
		private final List<Float> times = new ArrayList<>();
		private final float[] now = new float[CHANNELS];
		/** The keys met at speed (a blow landing, a body striking the floor): no easing into them. */
		private final java.util.BitSet sharp = new java.util.BitSet();
		private float[][] slopes, slopesOut;

		public int size() {
			return this.keys.size();
		}

		/** A key at {@code t}, holding everything as it was. */
		Actor at(float t) {
			this.slopes = null;
			this.times.add(t);
			this.keys.add(this.now.clone());
			return this;
		}

		/** This key is a blow or a landing: met at full speed, not eased into. */
		Actor hit() {
			this.sharp.set(this.keys.size() - 1);
			return this;
		}

		private Actor set(int channel, float value) {
			this.now[channel] = value;
			this.keys.getLast()[channel] = value;
			return this;
		}

		Actor pos(float ahead, float up) {
			return this.set(AHEAD, ahead).set(UP, up);
		}

		Actor side(float side) {
			return this.set(SIDE, side);
		}

		Actor air(float share) {
			return this.set(AIR, share);
		}

		Actor back(float share) {
			return this.set(BACK, share);
		}

		Actor far(float share) {
			return this.set(FAR, share);
		}

		Actor drop(float share) {
			return this.set(DROP, share);
		}

		Actor turn(float degrees) {
			return this.set(TURN, degrees);
		}

		Actor flip(float degrees) {
			return this.set(FLIP, degrees);
		}

		Actor roll(float degrees) {
			return this.set(ROLL, degrees);
		}

		Actor orbit(float degrees) {
			return this.set(ORBIT, degrees);
		}

		Actor bend(float bend, float twist) {
			return this.set(BEND, bend).set(TWIST, twist);
		}

		Actor head(float down) {
			return this.set(HEAD, down);
		}

		Actor right(float x, float out, float in) {
			return this.set(RAX, x).set(RAO, out).set(RAI, in);
		}

		Actor left(float x, float out, float in) {
			return this.set(LAX, x).set(LAO, out).set(LAI, in);
		}

		Actor arms(float x, float out) {
			return this.right(x, out, 0.0F).left(x, out, 0.0F);
		}

		Actor rleg(float x, float out, float knee) {
			return this.set(RLX, x).set(RLO, out).set(RK, knee);
		}

		Actor lleg(float x, float out, float knee) {
			return this.set(LLX, x).set(LLO, out).set(LK, knee);
		}

		Actor legs(float x, float out, float knee) {
			return this.rleg(x, out, knee).lleg(x, out, knee);
		}

		/** On the feet, the knees bent this much (degrees at the hip), the body sunk so the soles stay on the floor at {@code floor}. */
		Actor crouch(float degrees, float floor) {
			this.set(UP, floor - LEG * (1.0F - (float) Math.cos(Math.toRadians(degrees))));
			return this.legs(-degrees, 6.0F, degrees * 2.0F);
		}

		/** Standing easy. */
		Actor stand() {
			return this.set(UP, 0.0F).bend(0.0F, 0.0F).arms(0.0F, 4.0F).legs(0.0F, 2.0F, 0.0F).head(0.0F);
		}

		/** Knees to the chest, arms round them. */
		Actor tuck() {
			return this.bend(35.0F, 0.0F).arms(-55.0F, 6.0F).legs(-105.0F, 6.0F, 115.0F).head(20.0F);
		}

		/** Flying loose: arms and legs thrown out. */
		Actor flail() {
			return this.bend(-12.0F, 0.0F).right(-130.0F, 28.0F, 0.0F).left(-80.0F, 40.0F, 0.0F).rleg(-30.0F, 12.0F, 45.0F).lleg(15.0F, 14.0F, 25.0F)
				.head(-15.0F);
		}

		/** Lying on the floor, loose. */
		Actor lie() {
			return this.set(UP, LYING).bend(0.0F, 0.0F).right(-25.0F, 38.0F, 0.0F).left(-10.0F, 50.0F, 0.0F).rleg(-4.0F, 10.0F, 12.0F)
				.lleg(4.0F, 14.0F, 4.0F).head(0.0F);
		}

		/** Lying on the face, loose: the arms along the floor, not through it. */
		Actor lieFace() {
			return this.set(UP, LYING).bend(0.0F, 0.0F).right(8.0F, 42.0F, 0.0F).left(4.0F, 60.0F, 0.0F).rleg(4.0F, 9.0F, 0.0F).lleg(2.0F, 14.0F, 0.0F)
				.head(-6.0F);
		}

		public float first() {
			return this.times.getFirst();
		}

		public float last() {
			return this.times.getLast();
		}

		public float time(int key) {
			return this.times.get(key);
		}

		public float value(int key, int channel) {
			return this.keys.get(key)[channel];
		}

		/** Every channel at tick {@code t}, into {@code out}: a monotone cubic through the keys (Fritsch and Carlson's). */
		public float[] sample(float t, float[] out) {
			int n = this.keys.size();
			if (this.slopes == null) {
				slopes();
			}
			if (t <= this.times.get(0) || n == 1) {
				System.arraycopy(this.keys.get(0), 0, out, 0, CHANNELS);
				return out;
			}
			if (t >= this.times.get(n - 1)) {
				System.arraycopy(this.keys.get(n - 1), 0, out, 0, CHANNELS);
				return out;
			}
			int i = 0;
			while (t >= this.times.get(i + 1)) {
				i++;
			}
			float h = this.times.get(i + 1) - this.times.get(i), u = (t - this.times.get(i)) / h;
			float u2 = u * u, u3 = u2 * u;
			float h00 = 2.0F * u3 - 3.0F * u2 + 1.0F, h10 = u3 - 2.0F * u2 + u, h01 = -2.0F * u3 + 3.0F * u2, h11 = u3 - u2;
			float[] a = this.keys.get(i), b = this.keys.get(i + 1), sa = this.slopesOut[i], sb = this.slopes[i + 1];
			for (int c = 0; c < CHANNELS; c++) {
				out[c] = h00 * a[c] + h10 * h * sa[c] + h01 * b[c] + h11 * h * sb[c];
			}
			return out;
		}

		private void slopes() {
			int n = this.keys.size();
			float[][] in = new float[n][CHANNELS], out = new float[n][CHANNELS];
			for (int c = 0; c < CHANNELS; c++) {
				for (int i = 0; i < n; i++) {
					float d0 = i == 0 ? 0.0F : (this.keys.get(i)[c] - this.keys.get(i - 1)[c]) / (this.times.get(i) - this.times.get(i - 1));
					float d1 = i == n - 1 ? 0.0F : (this.keys.get(i + 1)[c] - this.keys.get(i)[c]) / (this.times.get(i + 1) - this.times.get(i));
					if (this.sharp.get(i)) {
						in[i][c] = d0 * 1.6F;
						out[i][c] = d1;
					} else if (i > 0 && i < n - 1 && d0 * d1 > 0.0F) {
						float h0 = this.times.get(i) - this.times.get(i - 1), h1 = this.times.get(i + 1) - this.times.get(i);
						float w0 = 2.0F * h1 + h0, w1 = h1 + 2.0F * h0;
						in[i][c] = out[i][c] = (w0 + w1) / (w0 / d0 + w1 / d1);
					}
				}
			}
			this.slopes = in;
			this.slopesOut = out;
		}
	}

	/** A key seen from the other side: what was to the right is to the left. The arms and legs stay whose they were. */
	public static float[] mirrored(float[] key) {
		for (int c : new int[] {SIDE, TURN, ROLL, ORBIT, TWIST}) {
			key[c] = -key[c];
		}
		return key;
	}

	/**
	 * Where a body is on the stage for a sampled key: {ahead, up, side, degrees swung round}, with the stage's own measures
	 * taken in ({@code air} the height it began at, {@code back} the way to the wall behind, {@code far} the clear way on,
	 * {@code drop} how far down past its floor it goes).
	 */
	public static float[] place(float[] key, float air, float back, float far, float drop) {
		float ahead = key[AHEAD] - key[BACK] * back + key[FAR] * far;
		float side = key[SIDE];
		double r = Math.toRadians(key[ORBIT]);
		float cos = (float) Math.cos(r), sin = (float) Math.sin(r);
		return new float[] {ahead * cos - side * sin, key[UP] + key[AIR] * air - key[DROP] * drop, side * cos + ahead * sin, key[ORBIT]};
	}
}
