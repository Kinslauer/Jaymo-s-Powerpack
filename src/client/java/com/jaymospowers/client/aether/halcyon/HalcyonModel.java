package com.jaymospowers.client.aether.halcyon;

import com.jaymospowers.aether.halcyon.HalcyonBody;

/**
 * Halcyon's voxel shapes, one cell a block. The body follows {@link HalcyonBody}, which is already in blocks; the fins,
 * flukes, spikes and markings are drawn up in the shape's own units and grown by {@link #S}.
 */
public final class HalcyonModel {
	/** Blocks per unit of the shape. */
	static final float S = HalcyonBody.SCALE;
	public static VoxelMesh body;
	public static VoxelMesh finLeft;
	public static VoxelMesh finRight;
	public static VoxelMesh flukes;
	public static VoxelMesh saddle;

	private HalcyonModel() {
	}

	public static void build() {
		body = VoxelMesh.build(new HalcyonModel.BodyGrid(), n(-26), n(-10), n(-10), n(27), n(11), n(11), 1.0F, 0.0F, 0.0F, 0.0F);
		finLeft = VoxelMesh.build(new HalcyonModel.FinGrid(1), n(-5), n(-22), n(-2), n(5), 2, n(2), 1.0F, 0.0F, 0.0F, 0.0F);
		finRight = VoxelMesh.build(new HalcyonModel.FinGrid(-1), n(-5), n(-22), n(-2), n(5), 2, n(2), 1.0F, 0.0F, 0.0F, 0.0F);
		flukes = VoxelMesh.build(new HalcyonModel.FlukeGrid(), n(-9), -3, n(-13), n(2), 3, n(14), 1.0F, 0.0F, 0.0F, 0.0F);
		saddle = VoxelMesh.build((x, y, z) -> {
			if (y == 0 && Math.abs(x) <= 1 && Math.abs(z) <= 1) {
				return 24;
			} else {
				return y == 1 && x == -1 && Math.abs(z) <= 1 ? 24 : 0;
			}
		}, -2, 0, -2, 3, 2, 3, 1.0F, 0.0F, 0.0F, 0.0F);
	}

	/** A shape-unit bound in blocks, rounded outward. */
	private static int n(int units) {
		return (int) (units < 0 ? Math.floor(units * S) : Math.ceil(units * S));
	}

	/** How far (in shape units) a point is from the heart of Malgrin's rot, ragged with noise. */
	private static float rot(float x, float y, float z) {
		x /= S;
		y /= S;
		z /= S;
		float dx = x - (float)HalcyonBody.PARASITE_ROOT.x / S;
		float top = y - HalcyonBody.centerY(x * S) / S;
		float d = (float)Math.sqrt(dx * dx * 0.6F + z * z * 0.8F) - Math.max(0.0F, top) * 0.4F;
		float n = VoxelNoise.fbm3(x * 0.15F, y * 0.15F, z * 0.15F, 911, 3);
		return d - n * 6.0F;
	}

	static final class BodyGrid implements VoxelMesh.Grid {
		private static final float[][] SPIKES = new float[][]{
			{-10.0F, -1.0F, 4.0F}, {-6.5F, 1.0F, 5.0F}, {-1.5F, -1.0F, 3.0F}, {1.5F, 1.0F, 4.0F}, {8.5F, -1.0F, 5.0F}, {11.5F, 1.0F, 3.0F}, {14.0F, -1.0F, 4.0F}
		};

		@Override
		public int material(int x, int y, int z) {
			float cx = x + 0.5F;
			float cy = y + 0.5F;
			float cz = z + 0.5F;
			if (HalcyonBody.inside(cx, cy, cz)) {
				return this.healthy(cx, cy, cz, x, y, z);
			} else {
				return this.spike(cx, cy, cz) ? 64 : 0;
			}
		}

		private boolean spike(float cx, float cy, float cz) {
			for (int i = 0; i < SPIKES.length; i++) {
				float sx = SPIKES[i][0] * S;
				float side = SPIKES[i][1];
				float sz = side * HalcyonBody.halfWidth(sx) * 0.74F;
				float base = HalcyonBody.backTop(sx, sz);
				if (!Float.isNaN(base)) {
					float h = SPIKES[i][2] * S;
					float t = (cy - base) / h;
					if (!(t < -0.2F) && !(t > 1.0F)) {
						float lean = side * 0.4F * t * h;
						float r = (1.3F * (1.0F - t) + 0.25F) * S;
						if ((cx - sx) * (cx - sx) + (cz - sz - lean) * (cz - sz - lean) < r * r) {
							return true;
						}
					}
				}
			}

			return false;
		}

		private int healthy(float cx, float cy, float cz, int x, int y, int z) {
			float hh = HalcyonBody.halfHeight(cx);
			float yr = (cy - HalcyonBody.centerY(cx)) / Math.max(hh, 0.1F);
			float s = HalcyonBody.s(cx);
			float side = Math.abs(cz) / Math.max(HalcyonBody.halfWidth(cx), 0.1F);
			if (Math.abs(cx - 17.5F * S) < 1.1F * S && Math.abs(yr + 0.12F) < 0.16F && side > 0.8F) {
				return 8;
			} else if (Math.abs(cx - 17.5F * S) < 1.8F * S && Math.abs(yr + 0.12F) < 0.26F && side > 0.82F) {
				return 1;
			} else if (s > 0.74F && Math.abs(yr - (-0.3F + (s - 0.74F) * 0.9F)) < 0.07F && side > 0.6F) {
				return 9;
			} else if (!(yr < -0.42F)) {
				if (yr < -0.12F && yr > -0.42F && side > 0.55F && s > 0.22F && s < 0.82F) {
					return Math.floorMod(x, 3) == 0 && Math.floorMod(y, 2) == 0 ? 7 : 3;
				} else if (yr < -0.12F) {
					return 2;
				} else {
					float moss = VoxelNoise.fbm2(cx * 0.12F / S, cz * 0.12F / S, 77, 3);
					if (yr > 0.55F && moss > 0.25F) {
						return 5;
					} else if (s > 0.8F && yr > 0.2F && VoxelNoise.rand(x, y, z, 5) < 0.12F) {
						return 6;
					} else {
						return yr > 0.45F ? 1 : 2;
					}
				}
			} else {
				return (z & 1) == 0 && s > 0.3F ? 4 : 3;
			}
		}

		@Override
		public int corrupted(int x, int y, int z) {
			float cx = x + 0.5F;
			float cy = y + 0.5F;
			float cz = z + 0.5F;
			if (!HalcyonBody.inside(cx, cy, cz)) {
				return this.spike(cx, cy, cz) ? 13 : 0;
			} else {
				float r = HalcyonModel.rot(cx, cy, cz);
				float yr = (cy - HalcyonBody.centerY(cx)) / Math.max(HalcyonBody.halfHeight(cx), 0.1F);
				if (r < 1.5F && yr > -0.1F) {
					return VoxelNoise.rand(x, y, z, 3) < 0.25F ? 12 : 11;
				} else {
					float vein = Math.abs(VoxelNoise.value3(cx * 0.18F / S, cy * 0.25F / S, cz * 0.18F / S, 41));
					if (r < 13.0F && vein < 0.05F) {
						return 12;
					} else {
						return r < 6.0F && yr > -0.25F && VoxelNoise.rand(x, y, z, 9) < 0.45F ? 11 : 0;
					}
				}
			}
		}

		@Override
		public float threshold(int x, int y, int z) {
			float r = HalcyonModel.rot(x + 0.5F, y + 0.5F, z + 0.5F);
			return Math.max(0.02F, Math.min(0.98F, 0.95F - (r + 4.0F) / 24.0F));
		}
	}

	static final class FinGrid implements VoxelMesh.Grid {
		private final int side;

		FinGrid(int side) {
			this.side = side;
		}

		@Override
		public int material(int x, int y, int z) {
			// span down -y (the renderer swings it out to her side), chord along x, thin across z
			float t = -y / (20.0F * S);
			if (!(t < 0.0F) && !(t > 1.0F)) {
				float half = (3.2F * (1.0F - t * 0.75F)) * S + (Math.floorMod(-y, 3) == 0 ? 0.6F : 0.0F);
				float thick = Math.max(0.5F, 1.2F * (1.0F - t * 0.6F) * S * 0.6F);
				float cx = x + 0.5F;
				float cz = z + 0.5F;
				float sweep = t * t * 3.0F * S;
				if (!(Math.abs(cx + sweep) > half) && !(Math.abs(cz) > thick)) {
					boolean edge = cx + sweep > half - 1.1F * S;
					if (edge) {
						return 10;
					} else if (cz * this.side > 0.0F) {
						return Math.floorMod(y, 5) == 0 ? 7 : 2;
					} else {
						return 3;
					}
				} else {
					return 0;
				}
			} else {
				return 0;
			}
		}
	}

	static final class FlukeGrid implements VoxelMesh.Grid {
		@Override
		public int material(int x, int y, int z) {
			float cx = (x + 0.5F) / S;
			float cy = (y + 0.5F) / S;
			float cz = (z + 0.5F) / S;
			float az = Math.abs(cz);
			if (az > 12.5F) {
				return 0;
			} else {
				float lead = -az * 0.45F;
				float trail = -6.5F + az * 0.1F - (az < 1.5F ? -2.0F : 0.0F);
				if (!(cx > lead + 1.5F) && !(cx < trail - az * 0.2F)) {
					float thick = 1.0F - az / 25.0F;
					if (Math.abs(cy) > thick) {
						return 0;
					} else if (az > 10.8F) {
						return 10;
					} else {
						return cy > 0.0F ? 1 : 3;
					}
				} else {
					return 0;
				}
			}
		}
	}
}
