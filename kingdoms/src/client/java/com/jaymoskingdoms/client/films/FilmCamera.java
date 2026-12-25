package com.jaymoskingdoms.client.films;

import net.minecraft.util.Mth;

/**
 * A film's camera on one unbroken path (a one-take film has no cuts: the camera flies from each thing it shows to the
 * next). The path is given as keys, each {the tick, where the eye is (f, s, how high), what it looks at (f, s, how
 * high), and the lens it was framed for (degrees, top to bottom)}, in the stage's measure, heights over the ground the
 * viewer stands on. Between the keys it runs on a smooth curve whose slopes are held back so that it never swings wide
 * of them, and the whole of it is then eased, so nothing about it starts or stops sharply.
 * <p>
 * A film never changes the game's field of view (Andy's rule for cutscenes). A key framed for a longer lens than the
 * game is showing is taken from nearer its subject instead, by as much as keeps the subject the same size on screen (no
 * more than {@link #DOLLY_MOST} blocks nearer: past that it stays a wider shot). A key may end with a lower most of its
 * own: one framed past somebody near the eye (over a shoulder) must not be moved in past them.
 */
final class FilmCamera {
	/** How wide the easing is (ticks), and the most a shot is moved in toward its subject (blocks). */
	static final double EASE = 9.0, DOLLY_MOST = 3.2;
	/** How many values a key carries after its tick. */
	static final int WIDE = 8;
	/** For each tick: {eye f, s, up, target f, s, up, the lens it was framed for, the most it may be moved in}. */
	final double[][] path;

	private FilmCamera(double[][] path) {
		this.path = path;
	}

	/** The path through {@code keys} over {@code length} ticks. */
	static FilmCamera through(double[][] keys, int length) {
		return new FilmCamera(curve(whole(keys, 0), length, WIDE));
	}

	/** {@code keys}, each with its own most to be moved in (DOLLY_MOST where it gives none) and its tick less {@code first}. */
	private static double[][] whole(double[][] keys, int first) {
		double[][] out = new double[keys.length][];
		for (int i = 0; i < keys.length; i++) {
			out[i] = java.util.Arrays.copyOf(keys[i], WIDE + 1);
			if (keys[i].length <= WIDE) {
				out[i][WIDE] = DOLLY_MOST;
			}
			out[i][0] -= first;
		}
		return out;
	}

	/**
	 * A path that rides with something that moves (the fifth, on his run): its keys' places are from where that thing
	 * is, and it runs from its first key's tick (tick 0 of it) to its last's.
	 */
	static FilmCamera riding(double[][] keys) {
		int first = (int)keys[0][0], last = (int)keys[keys.length - 1][0];
		return new FilmCamera(curve(whole(keys, first), last - first + 1, WIDE));
	}

	/** The camera at {@code tick} (and a part of one): {eye f, s, up, target f, s, up, lens, the most it may be moved in}. */
	double[] at(double tick) {
		double x = Mth.clamp(tick, 0.0, this.path.length - 1.001);
		int i = (int)x;
		double[] a = this.path[i], b = this.path[Math.min(i + 1, this.path.length - 1)], out = new double[WIDE];
		for (int j = 0; j < WIDE; j++) {
			out[j] = Mth.lerp(x - i, a[j], b[j]);
		}
		return out;
	}

	/** Where the eye of {@code shot} ({eye, target, lens, the most it may be moved in}) goes in a game whose field of view is {@code fov} degrees: {f, s, up}. */
	static double[] eye(double[] shot, double fov) {
		double dx = shot[0] - shot[3], dy = shot[1] - shot[4], dz = shot[2] - shot[5], far = Math.sqrt(dx * dx + dy * dy + dz * dz);
		double keep = Math.min(1.0, Math.tan(Math.toRadians(shot[6]) / 2.0) / Math.tan(Math.toRadians(Mth.clamp(fov, 30.0, 110.0)) / 2.0));
		double k = far < 1.0E-6 ? 1.0 : (far - Math.min(shot[7], far * (1.0 - keep))) / far;
		return new double[] {shot[3] + dx * k, shot[4] + dy * k, shot[5] + dz * k};
	}

	/** The keys' first {@code wide} values after the tick, for every tick: a curve through them, then eased. */
	private static double[][] curve(double[][] keys, int length, int wide) {
		int n = keys.length;
		double[][] slope = new double[n][wide];
		for (int j = 0; j < wide; j++) {
			for (int i = 0; i < n; i++) {
				double v = keys[i][j + 1], s;
				if (i == 0) {
					s = (keys[1][j + 1] - v) / (keys[1][0] - keys[0][0]);
				} else if (i == n - 1) {
					s = (v - keys[i - 1][j + 1]) / (keys[i][0] - keys[i - 1][0]);
				} else {
					double before = keys[i][0] - keys[i - 1][0], after = keys[i + 1][0] - keys[i][0];
					s = (before * before * keys[i + 1][j + 1] + (after * after - before * before) * v - after * after * keys[i - 1][j + 1])
						/ (before * after * (before + after));
				}
				// (held to the slopes of the two straight lines that meet here, so the curve doesn't overshoot far)
				double in = i == 0 ? Double.NaN : (v - keys[i - 1][j + 1]) / (keys[i][0] - keys[i - 1][0]);
				double out = i == n - 1 ? in : (keys[i + 1][j + 1] - v) / (keys[i + 1][0] - keys[i][0]);
				in = i == 0 ? out : in;
				double most = 1.9 * Math.min(Math.abs(in), Math.abs(out)) + 0.35 * Math.abs(s);
				slope[i][j] = Mth.clamp(s, -most, most);
			}
		}
		double[][] raw = new double[length][wide];
		int at = 0;
		for (int t = 0; t < length; t++) {
			double tick = Mth.clamp(t, keys[0][0], keys[n - 1][0]);
			while (at < n - 2 && tick > keys[at + 1][0]) {
				at++;
			}
			double span = keys[at + 1][0] - keys[at][0], u = (tick - keys[at][0]) / span, u2 = u * u, u3 = u2 * u;
			for (int j = 0; j < wide; j++) {
				raw[t][j] = (2.0 * u3 - 3.0 * u2 + 1.0) * keys[at][j + 1] + (u3 - 2.0 * u2 + u) * span * slope[at][j]
					+ (-2.0 * u3 + 3.0 * u2) * keys[at + 1][j + 1] + (u3 - u2) * span * slope[at + 1][j];
			}
		}
		int reach = (int)(EASE * 3.0) + 1;
		double[] weight = new double[reach * 2 + 1];
		double sum = 0.0;
		for (int i = -reach; i <= reach; i++) {
			sum += weight[i + reach] = Math.exp(-0.5 * (i / EASE) * (i / EASE));
		}
		double[][] eased = new double[length][wide];
		for (int t = 0; t < length; t++) {
			for (int i = -reach; i <= reach; i++) {
				double[] from = raw[Mth.clamp(t + i, 0, length - 1)];
				for (int j = 0; j < wide; j++) {
					eased[t][j] += from[j] * weight[i + reach] / sum;
				}
			}
		}
		return eased;
	}
}
