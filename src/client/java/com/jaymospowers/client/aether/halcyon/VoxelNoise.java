package com.jaymospowers.client.aether.halcyon;

public final class VoxelNoise {
	private VoxelNoise() {
	}

	public static int hash(int x, int y, int z, int seed) {
		int h = seed * 374761393 + x * 668265263 + y * Integer.MAX_VALUE + z * 1274126177;
		h = (h ^ h >>> 13) * 1274126177;
		return h ^ h >>> 16;
	}

	public static int hash2(int x, int z, int seed) {
		return hash(x, 0, z, seed);
	}

	public static float rand(int x, int y, int z, int seed) {
		return (hash(x, y, z, seed) & 16777215) / 1.6777216E7F;
	}

	public static float rand2(int x, int z, int seed) {
		return rand(x, 0, z, seed);
	}

	private static float fade(float t) {
		return t * t * t * (t * (t * 6.0F - 15.0F) + 10.0F);
	}

	private static float lerp(float a, float b, float t) {
		return a + (b - a) * t;
	}

	public static float value2(float x, float z, int seed) {
		int x0 = (int)Math.floor(x);
		int z0 = (int)Math.floor(z);
		float fx = fade(x - x0);
		float fz = fade(z - z0);
		float a = rand2(x0, z0, seed);
		float b = rand2(x0 + 1, z0, seed);
		float c = rand2(x0, z0 + 1, seed);
		float d = rand2(x0 + 1, z0 + 1, seed);
		return lerp(lerp(a, b, fx), lerp(c, d, fx), fz) * 2.0F - 1.0F;
	}

	public static float value3(float x, float y, float z, int seed) {
		int x0 = (int)Math.floor(x);
		int y0 = (int)Math.floor(y);
		int z0 = (int)Math.floor(z);
		float fx = fade(x - x0);
		float fy = fade(y - y0);
		float fz = fade(z - z0);
		float c000 = rand(x0, y0, z0, seed);
		float c100 = rand(x0 + 1, y0, z0, seed);
		float c010 = rand(x0, y0 + 1, z0, seed);
		float c110 = rand(x0 + 1, y0 + 1, z0, seed);
		float c001 = rand(x0, y0, z0 + 1, seed);
		float c101 = rand(x0 + 1, y0, z0 + 1, seed);
		float c011 = rand(x0, y0 + 1, z0 + 1, seed);
		float c111 = rand(x0 + 1, y0 + 1, z0 + 1, seed);
		float x00 = lerp(c000, c100, fx);
		float x10 = lerp(c010, c110, fx);
		float x01 = lerp(c001, c101, fx);
		float x11 = lerp(c011, c111, fx);
		return lerp(lerp(x00, x10, fy), lerp(x01, x11, fy), fz) * 2.0F - 1.0F;
	}

	public static float fbm2(float x, float z, int seed, int octaves) {
		float sum = 0.0F;
		float amp = 1.0F;
		float norm = 0.0F;

		for (int i = 0; i < octaves; i++) {
			sum += value2(x, z, seed + i * 31) * amp;
			norm += amp;
			amp *= 0.5F;
			x *= 2.03F;
			z *= 2.03F;
		}

		return sum / norm;
	}

	public static float fbm3(float x, float y, float z, int seed, int octaves) {
		float sum = 0.0F;
		float amp = 1.0F;
		float norm = 0.0F;

		for (int i = 0; i < octaves; i++) {
			sum += value3(x, y, z, seed + i * 57) * amp;
			norm += amp;
			amp *= 0.5F;
			x *= 2.01F;
			y *= 2.01F;
			z *= 2.01F;
		}

		return sum / norm;
	}

	public static float ridge2(float x, float z, int seed) {
		return 1.0F - Math.abs(value2(x, z, seed));
	}

	public static float clamp(float v, float lo, float hi) {
		return v < lo ? lo : (v > hi ? hi : v);
	}

	public static float smoothstep(float e0, float e1, float x) {
		float t = clamp((x - e0) / (e1 - e0), 0.0F, 1.0F);
		return t * t * (3.0F - 2.0F * t);
	}
}
