package com.jaymospowers.client.aether.halcyon;

import com.jaymospowers.aether.halcyon.Malgrin;
import net.minecraft.world.phys.Vec3;

public final class MalgrinModel {
	public static final float CELL = 0.25F;
	public static VoxelMesh body;
	public static VoxelMesh jaw;
	public static VoxelMesh smallEye;
	public static VoxelMesh bigEye;
	public static final VoxelMesh[] SEGMENTS = new VoxelMesh[10];
	public static final float JAW_HINGE_Y = 2.7F;
	public static final float JAW_HINGE_Z = 0.2F;

	private MalgrinModel() {
	}

	public static void build() {
		body = VoxelMesh.build((x, y, z) -> part(x, y, z, false), -16, 0, -14, 17, 50, 14, 0.25F, 0.0F, 0.0F, 0.0F);
		jaw = VoxelMesh.build((x, y, z) -> part(x, y, z, true), -16, 0, -14, 17, 50, 14, 0.25F, 0.0F, 2.7F, 0.2F);
		smallEye = VoxelMesh.build(MalgrinModel::smallEyeCell, -2, -2, 0, 3, 3, 1, 0.25F, 0.125F, 0.125F, 0.0F);
		bigEye = VoxelMesh.build(MalgrinModel::bigEyeCell, -5, -5, 0, 6, 6, 2, 0.25F, 0.125F, 0.125F, 0.0F);

		for (int i = 0; i < SEGMENTS.length; i++) {
			int w = Math.max(2, 5 - i / 2);
			int len = 5;
			int idx = i;
			SEGMENTS[i] = VoxelMesh.build((x, y, z) -> {
				if (y < 0 || y >= len || Math.abs(x + 0.5F) > w / 2.0F || Math.abs(z + 0.5F) > w / 2.0F) {
					return 0;
				} else if (z == w / 2 - 1 + (w % 2 == 0 ? 0 : 0) && (y + idx) % 3 != 0) {
					return 21;
				} else {
					return (y + idx) % 4 == 0 && x == 0 ? 15 : 20;
				}
			}, -4, 0, -4, 4, len, 4, 0.25F, 0.0F, 0.0F, 0.0F);
		}
	}

	private static float mouthY(float x) {
		return 2.4F + 0.09F * x * x;
	}

	private static int part(int x, int y, int z, boolean jawPart) {
		float px = (x + 0.5F) * 0.25F;
		float py = (y + 0.5F) * 0.25F;
		float pz = (z + 0.5F) * 0.25F;
		boolean inHead = ellipsoid(px, py, pz, 0.0F, 5.2F, 0.1F, 2.9F, 3.3F, 2.3F) && py > 2.1F;
		boolean inChin = ellipsoid(px, py, pz, 0.0F, 2.9F, 0.4F, 2.3F, 1.4F, 1.8F);
		float torsoR = py < 1.0F ? 3.0F - py * 1.2F : 1.75F + Math.max(0.0F, py - 1.6F) * 0.3F;
		boolean inTorso = py < 2.9F && px * px / (torsoR * torsoR) + pz * pz / (torsoR * torsoR * 0.75F) < 1.0F;
		boolean inRoots = false;
		if (py < 1.0F) {
			for (int i = 0; i < 6; i++) {
				double a = i * Math.PI / 3.0 + 0.4;
				float rx = (float)Math.cos(a);
				float rz = (float)Math.sin(a);
				float along = px * rx + pz * rz;
				float across = Math.abs(-px * rz + pz * rx);
				float dip = along * 0.28F;
				if (along > 1.5F && along < 5.5F && across < 0.45F - along * 0.05F && py < 0.75F - dip + 0.4F && py > -dip - 0.2F) {
					inRoots = true;
				}
			}
		}

		boolean inCrown = false;

		for (int ix = 0; ix < 9; ix++) {
			double a = ix * Math.PI * 2.0 / 9.0 + 0.2;
			float bx = (float)Math.cos(a) * 1.9F;
			float bz = (float)Math.sin(a) * 1.5F - 0.2F;
			float baseY = 7.3F + (float)Math.sin(a * 2.0) * 0.3F;
			float h = 1.6F + ix * 7 % 4 * 0.55F + (Math.abs(Math.sin(a)) < 0.5 ? 0.8F : 0.0F);
			float t = (py - baseY) / h;
			if (!(t < 0.0F) && !(t > 1.0F)) {
				float ox = bx + (float)Math.cos(a) * t * h * 0.45F;
				float oz = bz + (float)Math.sin(a) * t * h * 0.35F;
				float r = 0.55F * (1.0F - t) + 0.08F;
				if ((px - ox) * (px - ox) + (pz - oz) * (pz - oz) < r * r) {
					inCrown = true;
				}
			}
		}

		if (inCrown) {
			return jawPart ? 0 : 22;
		} else if (!inHead && !inChin && !inTorso && !inRoots) {
			return 0;
		} else {
			for (Vec3 e : Malgrin.EYES) {
				if (dist2(px, py, pz, (float)e.x, (float)e.y, (float)e.z) < 0.4096F && pz > (float)e.z - 0.3F) {
					return jawPart ? 0 : 25;
				}
			}

			Vec3 be = Malgrin.BIG_EYE;
			if (dist2(px, py, pz, (float)be.x, (float)be.y, (float)be.z - 0.3F) < 2.0163999F && pz > 0.9F) {
				return jawPart ? 0 : 25;
			} else {
				float my = mouthY(px);
				boolean front = pz > 1.0F;
				boolean belowGrin = py < my;
				if (jawPart != (belowGrin && py > 1.8F && Math.abs(px) < 2.6F && (inHead || inChin))) {
					return 0;
				} else if (front && Math.abs(px) < 2.2F && Math.abs(py - my) < 0.22F) {
					return 18;
				} else if (front && Math.abs(px) < 2.1F && Math.abs(py - (my + 0.3F)) < 0.13F && Math.floorMod((int)Math.floor(px * 4.0F), 3) == 0) {
					return 19;
				} else if (front && Math.abs(px) < 1.9F && Math.abs(py - (my - 0.3F)) < 0.13F && Math.floorMod((int)Math.floor(px * 4.0F) + 1, 3) == 0) {
					return 19;
				} else if (inRoots) {
					return VoxelNoise.rand(x, y, z, 31) < 0.15F ? 21 : 23;
				} else {
					float crack = Math.abs(VoxelNoise.value3(px * 0.9F, py * 0.6F, pz * 0.9F, 23));
					if (crack < 0.07F && py > 1.0F) {
						return 27;
					} else {
						return !(py > 6.1F) && (!(Math.abs(px) > 2.2F) || !(py > 3.5F)) ? 14 : 15;
					}
				}
			}
		}
	}

	private static boolean ellipsoid(float x, float y, float z, float cx, float cy, float cz, float rx, float ry, float rz) {
		float dx = (x - cx) / rx;
		float dy = (y - cy) / ry;
		float dz = (z - cz) / rz;
		return dx * dx + dy * dy + dz * dz < 1.0F;
	}

	private static float dist2(float x, float y, float z, float a, float b, float c) {
		return (x - a) * (x - a) + (y - b) * (y - b) + (z - c) * (z - c);
	}

	private static int smallEyeCell(int x, int y, int z) {
		int r2 = x * x + y * y;
		if (r2 > 5) {
			return 0;
		} else if (x == 0 && y == 0) {
			return 17;
		} else if (x == -1 && y == 1) {
			return 29;
		} else {
			return r2 >= 4 ? 30 : 16;
		}
	}

	private static int bigEyeCell(int x, int y, int z) {
		int r2 = x * x + y * y;
		if (r2 > 27) {
			return 0;
		} else if (z == 0) {
			return 30;
		} else if ((x != 0 || Math.abs(y) > 4) && (Math.abs(x) != 1 || Math.abs(y) > 1)) {
			if ((x != -3 || y != 2) && (x != -2 || y != 3) && (x != -3 || y != 3)) {
				return r2 >= 18 ? 30 : 16;
			} else {
				return 29;
			}
		} else {
			return 17;
		}
	}
}
