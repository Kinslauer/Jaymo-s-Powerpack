package com.jaymospowers.client.power.nanite.seed;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Plain colored cubes, all turned the same way (whatever way the pose turns them): worked out once per drawing, then
 * each cube is just its middle, size, color and light. Drawn with a plain white texture, so they show their color.
 */
public final class CubeBatch {
	/** Corner numbers: bit 0 = +X, bit 1 = +Y, bit 2 = +Z (the winding the game uses for each side). */
	private static final int[][] FACE_CORNERS = {
		{0, 4, 6, 2}, {5, 1, 3, 7}, {5, 4, 0, 1}, {3, 2, 6, 7}, {1, 0, 2, 3}, {4, 5, 7, 6}
	};
	private static final float[][] NORMALS = {{-1, 0, 0}, {1, 0, 0}, {0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}};
	/** How much darker each side is than the top (the game's own block shading: sides, bottom). */
	private static final float[] SHADE = {0.6F, 0.6F, 0.5F, 1.0F, 0.8F, 0.8F};

	private final Matrix4f matrix;
	private final float[] axes = new float[9];
	private final float[] normals = new float[18];
	/** Straight up (turned like everything else): for cubes lit evenly, like a block in the world, not like a mob. */
	private final float[] up = new float[3];
	private final Vector3f center = new Vector3f();
	private final float[] corners = new float[24];

	/** A batch for cubes drawn with this pose. */
	public static CubeBatch of(final PoseStack.Pose pose) {
		return new CubeBatch(pose);
	}

	CubeBatch(final PoseStack.Pose pose) {
		this.matrix = pose.pose();
		final Vector3f v = new Vector3f();
		for (int a = 0; a < 3; a++) {
			this.matrix.transformDirection(a == 0 ? 1.0F : 0.0F, a == 1 ? 1.0F : 0.0F, a == 2 ? 1.0F : 0.0F, v);
			this.axes[a * 3] = v.x;
			this.axes[a * 3 + 1] = v.y;
			this.axes[a * 3 + 2] = v.z;
		}
		pose.transformNormal(0.0F, 1.0F, 0.0F, v);
		this.up[0] = v.x;
		this.up[1] = v.y;
		this.up[2] = v.z;
		for (int face = 0; face < 6; face++) {
			pose.transformNormal(NORMALS[face][0], NORMALS[face][1], NORMALS[face][2], v);
			this.normals[face * 3] = v.x;
			this.normals[face * 3 + 1] = v.y;
			this.normals[face * 3 + 2] = v.z;
		}
	}

	/**
	 * One cube: its middle (in the pose's space before turning), half its size, color (ARGB), light and overlay.
	 * Shaded: each side as much darker as a block's side is in the world (and no mob-style lighting on top).
	 */
	public void cube(final VertexConsumer buffer, final float x, final float y, final float z, final float half, final int color, final int light,
		final int overlay, final boolean shaded) {
		this.matrix.transformPosition(x, y, z, this.center);
		for (int corner = 0; corner < 8; corner++) {
			final float sx = (corner & 1) != 0 ? half : -half;
			final float sy = (corner & 2) != 0 ? half : -half;
			final float sz = (corner & 4) != 0 ? half : -half;
			this.corners[corner * 3] = this.center.x + sx * this.axes[0] + sy * this.axes[3] + sz * this.axes[6];
			this.corners[corner * 3 + 1] = this.center.y + sx * this.axes[1] + sy * this.axes[4] + sz * this.axes[7];
			this.corners[corner * 3 + 2] = this.center.z + sx * this.axes[2] + sy * this.axes[5] + sz * this.axes[8];
		}
		for (int face = 0; face < 6; face++) {
			final int faceColor = shaded ? shade(color, SHADE[face]) : color;
			final float nx = shaded ? this.up[0] : this.normals[face * 3];
			final float ny = shaded ? this.up[1] : this.normals[face * 3 + 1];
			final float nz = shaded ? this.up[2] : this.normals[face * 3 + 2];
			for (int corner : FACE_CORNERS[face]) {
				buffer.addVertex(this.corners[corner * 3], this.corners[corner * 3 + 1], this.corners[corner * 3 + 2], faceColor, 0.5F, 0.5F, overlay, light,
					nx, ny, nz);
			}
		}
	}

	/**
	 * One cube, only the sides facing the camera: for cubes given relative to the camera (the camera at 0, 0, 0, world
	 * axes), which is how grains in the world are drawn. Half the work of {@link #cube} for the same picture.
	 */
	public void cubeToward(final VertexConsumer buffer, final float x, final float y, final float z, final float half, final int color, final int light,
		final int overlay, final boolean shaded) {
		this.cubeToward(buffer, x, y, z, half, half, color, light, overlay, shaded);
	}

	/** The same, {@code halfY} tall (a drop drawn out as it falls). */
	public void cubeToward(final VertexConsumer buffer, final float x, final float y, final float z, final float half, final float halfY, final int color,
		final int light, final int overlay, final boolean shaded) {
		this.matrix.transformPosition(x, y, z, this.center);
		for (int corner = 0; corner < 8; corner++) {
			final float sx = (corner & 1) != 0 ? half : -half;
			final float sy = (corner & 2) != 0 ? halfY : -halfY;
			final float sz = (corner & 4) != 0 ? half : -half;
			this.corners[corner * 3] = this.center.x + sx * this.axes[0] + sy * this.axes[3] + sz * this.axes[6];
			this.corners[corner * 3 + 1] = this.center.y + sx * this.axes[1] + sy * this.axes[4] + sz * this.axes[7];
			this.corners[corner * 3 + 2] = this.center.z + sx * this.axes[2] + sy * this.axes[5] + sz * this.axes[8];
		}
		for (int face = 0; face < 6; face++) {
			final float c = face < 2 ? x : face < 4 ? y : z;
			final float extent = face == 2 || face == 3 ? halfY : half;
			// the camera is at 0: a side shows if the camera is on its outer side
			if ((face & 1) == 0 ? c < extent : c > -extent) {
				continue;
			}
			final int faceColor = shaded ? shade(color, SHADE[face]) : color;
			final float nx = shaded ? this.up[0] : this.normals[face * 3];
			final float ny = shaded ? this.up[1] : this.normals[face * 3 + 1];
			final float nz = shaded ? this.up[2] : this.normals[face * 3 + 2];
			for (int corner : FACE_CORNERS[face]) {
				buffer.addVertex(this.corners[corner * 3], this.corners[corner * 3 + 1], this.corners[corner * 3 + 2], faceColor, 0.5F, 0.5F, overlay, light,
					nx, ny, nz);
			}
		}
	}

	/**
	 * One side of a cube (0 to 5: -x, +x, -y, +y, -z, +z), if the camera is on its outer side: a grain lying flush in a
	 * block's face, drawn just as the face itself would be. Relative to the camera, like {@link #cubeToward}.
	 */
	public void side(final VertexConsumer buffer, final float x, final float y, final float z, final float half, final int side, final int color,
		final int light, final int overlay) {
		final float c = side < 2 ? x : side < 4 ? y : z;
		if ((side & 1) == 0 ? c < half : c > -half) {
			return;
		}
		this.matrix.transformPosition(x, y, z, this.center);
		final int faceColor = shade(color, SHADE[side]);
		for (int corner : FACE_CORNERS[side]) {
			final float sx = (corner & 1) != 0 ? half : -half;
			final float sy = (corner & 2) != 0 ? half : -half;
			final float sz = (corner & 4) != 0 ? half : -half;
			buffer.addVertex(this.center.x + sx * this.axes[0] + sy * this.axes[3] + sz * this.axes[6],
				this.center.y + sx * this.axes[1] + sy * this.axes[4] + sz * this.axes[7],
				this.center.z + sx * this.axes[2] + sy * this.axes[5] + sz * this.axes[8], faceColor, 0.5F, 0.5F, overlay, light,
				this.up[0], this.up[1], this.up[2]);
		}
	}

	private static int shade(final int color, final float by) {
		final int r = Math.round(((color >> 16) & 0xFF) * by);
		final int g = Math.round(((color >> 8) & 0xFF) * by);
		final int b = Math.round((color & 0xFF) * by);
		return (color & 0xFF000000) | (r << 16) | (g << 8) | b;
	}
}
