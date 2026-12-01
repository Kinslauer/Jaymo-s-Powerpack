package com.jaymospowers.client.aether.halcyon;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * A voxel creature's surface as plain quads, drawn through the normal entity pipeline (no shaders of our own, so it
 * behaves under Iris). Built once from a {@link Grid}: every open face of a solid cell becomes one quad, with corner
 * ambient occlusion baked into its shade, a healthy and a rotten atlas tile, and the rot threshold at which it turns.
 * Each frame {@link #draw} picks the tile from the creature's corruption, so the rot recedes cell by cell in noise order.
 *
 * <p>The atlas ({@code voxel_atlas.png}) is 128x128: 8x8 tiles of 16px, tile = material - 1. Material
 * {@value #ONLY_WHEN_ROTTEN} is a growth that exists only while the rot holds.
 */
public final class VoxelMesh {
	public static final int ONLY_WHEN_ROTTEN = 64;
	/** Tiles that light themselves: glow spots, the cyan eye, rot veins, crystal, the parasite's eyes, tentacle glow, crown, crack, rings. */
	private static final boolean[] EMISSIVE = new boolean[64];
	static {
		for (int t : new int[]{6, 7, 11, 12, 15, 20, 21, 26, 27, 28, 29}) {
			EMISSIVE[t] = true;
		}
	}

	private static final int[][] DIRS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

	/** Per quad: 4 corners x (x, y, z, u, v, shade). */
	private final float[] verts;
	/** Per quad: normal x, y, z. */
	private final float[] normals;
	/** Per quad: healthy tile, rotten tile. */
	private final byte[] tiles;
	private final float[] thresholds;
	public final int quads;

	private VoxelMesh(float[] verts, float[] normals, byte[] tiles, float[] thresholds, int quads) {
		this.verts = verts;
		this.normals = normals;
		this.tiles = tiles;
		this.thresholds = thresholds;
		this.quads = quads;
	}

	/** Bends a vertex in model space before it's drawn (the whale's swim wave). */
	public interface Warp {
		float dy(float x, float y, float z);
	}

	/** How one draw looks: how rotten, how bright the lit tiles are, a hurt flash. */
	public static final class Look {
		public float corruption;
		/** Brightness of the whale's own lights (tiles 6 and 7), dimmed while the rot holds. */
		public float lights = 1.0F;
		/** 0..1 white-pink flash when hit. */
		public float flash;
		/** Extra brightness on the lit tiles, 0..1. */
		public float glow;
		public int light = LightCoordsUtil.FULL_BRIGHT;
	}

	public void draw(PoseStack.Pose pose, VertexConsumer vc, Look look, Warp warp) {
		Matrix4f mat = pose.pose();
		Matrix3f nm = pose.normal();
		Vector3f p = new Vector3f();
		Vector3f n = new Vector3f();
		for (int q = 0; q < this.quads; q++) {
			int healthy = this.tiles[q * 2];
			int rotten = this.tiles[q * 2 + 1];
			int tile = rotten != healthy && look.corruption > this.thresholds[q] ? rotten : healthy;
			if (tile >= 62 || tile < 0) {
				continue;
			}
			boolean lit = EMISSIVE[tile];
			int light = lit ? LightCoordsUtil.FULL_BRIGHT : look.light;
			float tu = (tile & 7) * 16.0F, tv = (tile >> 3) * 16.0F;
			nm.transform(this.normals[q * 3], this.normals[q * 3 + 1], this.normals[q * 3 + 2], n).normalize();
			for (int k = 0; k < 4; k++) {
				int o = (q * 4 + k) * 6;
				float x = this.verts[o], y = this.verts[o + 1], z = this.verts[o + 2];
				if (warp != null) {
					y += warp.dy(x, y, z);
				}
				mat.transformPosition(x, y, z, p);
				float shade = lit ? Math.min(1.0F, look.lights * (1.0F + look.glow * 0.3F)) : this.verts[o + 5];
				float r = shade, g = shade, b = shade;
				if (look.flash > 0.0F) {
					float f = Math.min(0.45F, look.flash * 0.4F);
					r = r + (1.0F - r) * f;
					g = g + (0.86F - g) * f;
					b = b + (0.95F - b) * f;
				}
				int color = 0xFF000000 | (int) (Math.min(1.0F, r) * 255) << 16 | (int) (Math.min(1.0F, g) * 255) << 8 | (int) (Math.min(1.0F, b) * 255);
				float u = (tu + Math.clamp(this.verts[o + 3], 0.0F, 1.0F) * 16.0F) / 128.0F;
				float v = (tv + Math.clamp(this.verts[o + 4], 0.0F, 1.0F) * 16.0F) / 128.0F;
				vc.addVertex(p.x, p.y, p.z, color, u, v, OverlayTexture.NO_OVERLAY, light, n.x, n.y, n.z);
			}
		}
	}

	public static VoxelMesh build(Grid grid, int x0, int y0, int z0, int x1, int y1, int z1, float size, float ox, float oy, float oz) {
		int nx = x1 - x0, ny = y1 - y0, nz = z1 - z0;
		int[] mat = new int[nx * ny * nz];
		for (int x = 0; x < nx; x++) {
			for (int y = 0; y < ny; y++) {
				for (int z = 0; z < nz; z++) {
					mat[(x * ny + y) * nz + z] = grid.material(x + x0, y + y0, z + z0);
				}
			}
		}
		int faces = 0;
		for (int x = 0; x < nx; x++) {
			for (int y = 0; y < ny; y++) {
				for (int z = 0; z < nz; z++) {
					if (mat[(x * ny + y) * nz + z] != 0) {
						for (int[] d : DIRS) {
							if (!solid(mat, nx, ny, nz, x + d[0], y + d[1], z + d[2])) {
								faces++;
							}
						}
					}
				}
			}
		}
		float[] verts = new float[faces * 4 * 6];
		float[] normals = new float[faces * 3];
		byte[] tiles = new byte[faces * 2];
		float[] thresholds = new float[faces];
		int q = 0;
		for (int x = 0; x < nx; x++) {
			for (int y = 0; y < ny; y++) {
				for (int z = 0; z < nz; z++) {
					int m = mat[(x * ny + y) * nz + z];
					if (m == 0) {
						continue;
					}
					int gx = x + x0, gy = y + y0, gz = z + z0;
					int corrupt = grid.corrupted(gx, gy, gz);
					float thr = grid.threshold(gx, gy, gz);
					for (int di = 0; di < 6; di++) {
						int[] d = DIRS[di];
						if (solid(mat, nx, ny, nz, x + d[0], y + d[1], z + d[2])) {
							continue;
						}
						emitFace(verts, q, mat, nx, ny, nz, x, y, z, di, size, gx, gy, gz, ox, oy, oz);
						normals[q * 3] = d[0];
						normals[q * 3 + 1] = d[1];
						normals[q * 3 + 2] = d[2];
						tiles[q * 2] = (byte) (m - 1);
						tiles[q * 2 + 1] = (byte) ((corrupt == 0 ? m : corrupt) - 1);
						thresholds[q] = thr;
						q++;
					}
				}
			}
		}
		return new VoxelMesh(verts, normals, tiles, thresholds, q);
	}

	private static boolean solid(int[] mat, int nx, int ny, int nz, int x, int y, int z) {
		return x >= 0 && y >= 0 && z >= 0 && x < nx && y < ny && z < nz && mat[(x * ny + y) * nz + z] != 0;
	}

	private static void emitFace(float[] out, int q, int[] mat, int nx, int ny, int nz, int x, int y, int z, int di, float size, int gx, int gy, int gz,
		float ox, float oy, float oz) {
		int[] n = DIRS[di];
		float[][] c = faceCorners(di);
		int[] u = new int[3];
		int[] v = new int[3];
		axes(di, u, v);
		int[] ao = new int[4];
		for (int k = 0; k < 4; k++) {
			int su = c[k][axisIndex(u)] > 0.5F ? 1 : -1;
			int sv = c[k][axisIndex(v)] > 0.5F ? 1 : -1;
			int px = x + n[0], py = y + n[1], pz = z + n[2];
			boolean s1 = solid(mat, nx, ny, nz, px + u[0] * su, py + u[1] * su, pz + u[2] * su);
			boolean s2 = solid(mat, nx, ny, nz, px + v[0] * sv, py + v[1] * sv, pz + v[2] * sv);
			boolean cc = solid(mat, nx, ny, nz, px + u[0] * su + v[0] * sv, py + u[1] * su + v[1] * sv, pz + u[2] * su + v[2] * sv);
			ao[k] = s1 && s2 ? 0 : 3 - ((s1 ? 1 : 0) + (s2 ? 1 : 0) + (cc ? 1 : 0));
		}
		// start the quad on the corner pair that splits the AO gradient the right way
		int start = ao[0] + ao[2] > ao[1] + ao[3] ? 0 : 1;
		float cu = (gx * u[0] + gy * u[1] + gz * u[2]) * size;
		float cv = (gx * v[0] + gy * v[1] + gz * v[2]) * size;
		float baseU = (float) Math.floor(cu + 1.0E-4F);
		float baseV = (float) Math.floor(cv + 1.0E-4F);
		for (int k = 0; k < 4; k++) {
			int idx = (start + k) & 3;
			float lx = gx + c[idx][0], ly = gy + c[idx][1], lz = gz + c[idx][2];
			int o = (q * 4 + k) * 6;
			out[o] = lx * size - ox;
			out[o + 1] = ly * size - oy;
			out[o + 2] = lz * size - oz;
			out[o + 3] = (lx * u[0] + ly * u[1] + lz * u[2]) * size - baseU;
			out[o + 4] = 1.0F - ((lx * v[0] + ly * v[1] + lz * v[2]) * size - baseV);
			out[o + 5] = (90 + ao[idx] * 55) / 255.0F;
		}
	}

	private static int axisIndex(int[] a) {
		return a[0] != 0 ? 0 : (a[1] != 0 ? 1 : 2);
	}

	private static void axes(int di, int[] u, int[] v) {
		switch (di) {
			case 0, 1 -> {
				u[2] = 1;
				v[1] = 1;
			}
			case 2, 3 -> {
				u[0] = 1;
				v[2] = 1;
			}
			default -> {
				u[0] = 1;
				v[1] = 1;
			}
		}
	}

	private static float[][] faceCorners(int di) {
		return switch (di) {
			case 0 -> new float[][]{{1, 0, 0}, {1, 1, 0}, {1, 1, 1}, {1, 0, 1}};
			case 1 -> new float[][]{{0, 0, 1}, {0, 1, 1}, {0, 1, 0}, {0, 0, 0}};
			case 2 -> new float[][]{{0, 1, 0}, {0, 1, 1}, {1, 1, 1}, {1, 1, 0}};
			case 3 -> new float[][]{{0, 0, 0}, {1, 0, 0}, {1, 0, 1}, {0, 0, 1}};
			case 4 -> new float[][]{{1, 0, 1}, {1, 1, 1}, {0, 1, 1}, {0, 0, 1}};
			default -> new float[][]{{0, 0, 0}, {0, 1, 0}, {1, 1, 0}, {1, 0, 0}};
		};
	}

	/** The shape: a material per cell (0 = empty), what it turns to under the rot, and when it turns back. */
	public interface Grid {
		int material(int x, int y, int z);

		default int corrupted(int x, int y, int z) {
			return 0;
		}

		default float threshold(int x, int y, int z) {
			return 0.5F;
		}
	}
}
