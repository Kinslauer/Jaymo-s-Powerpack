package com.jaymospowers.power.zfighter.outer;

/** The chances and the smooth noises of one world's ground, worked out from its seed and a place alone. */
class OuterNoise {
	private final long seed;

	OuterNoise(long seed) {
		this.seed = seed;
	}

	private static double unit(long h) {
		h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
		h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
		return ((h ^ h >>> 31) >>> 11) * 0x1.0p-53;
	}

	/** 0 to 1, the same always at a place, for each {@code salt}. */
	double at(int salt, int x, int z) {
		return unit(this.seed + salt * 0x632BE59BD9B4E019L + x * 0x9E3779B97F4A7C15L + z * 0xC2B2AE3D27D4EB4FL);
	}

	double at(int salt, int x, int y, int z) {
		return unit(this.seed + salt * 0x632BE59BD9B4E019L + x * 0x9E3779B97F4A7C15L + z * 0xC2B2AE3D27D4EB4FL + y * 0x165667B19E3779F9L);
	}

	static double smooth(double t) {
		return t * t * (3.0 - 2.0 * t);
	}

	static double ease(double t) {
		return smooth(Math.clamp(t, 0.0, 1.0));
	}

	static double lerp(double t, double from, double to) {
		return from + (to - from) * t;
	}

	/** Smooth noise, 0 to 1, one bump to a block of {@code x} and {@code z}. */
	double soft(int salt, double x, double z) {
		int x0 = (int) Math.floor(x), z0 = (int) Math.floor(z);
		double u = smooth(x - x0), v = smooth(z - z0);
		double a = this.at(salt, x0, z0), b = this.at(salt, x0 + 1, z0), c = this.at(salt, x0, z0 + 1), d = this.at(salt, x0 + 1, z0 + 1);
		return a + (b - a) * u + (c - a + (a - b - c + d) * u) * v;
	}

	/** The same in three octaves. */
	double broad(int salt, double x, double z) {
		return this.soft(salt, x, z) * 0.58 + this.soft(salt + 1, x * 2.13 + 31.7, z * 2.13 - 11.3) * 0.28 + this.soft(salt + 2, x * 4.4 - 5.1, z * 4.4 + 17.9) * 0.14;
	}

	double solid(int salt, double x, double y, double z) {
		int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y), z0 = (int) Math.floor(z);
		double u = smooth(x - x0), w = smooth(y - y0), v = smooth(z - z0), out = 0.0;
		for (int i = 0; i < 8; i++) {
			int a = i & 1, b = i >> 1 & 1, c = i >> 2;
			out += this.at(salt, x0 + a, y0 + b, z0 + c) * (a == 1 ? u : 1.0 - u) * (b == 1 ? w : 1.0 - w) * (c == 1 ? v : 1.0 - v);
		}
		return out;
	}

	/** How near the middle of a winding line {@code x}, {@code z} is, 0 on it, 1 well off it. */
	double line(int salt, double x, double z, double wide) {
		return Math.min(1.0, Math.abs(this.soft(salt, x, z) * 0.7 + this.soft(salt + 1, x * 2.0, z * 2.0) * 0.3 - 0.5) / wide);
	}
}
