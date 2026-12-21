/*
 * Ported from Limb by Limb (https://github.com/sh4de0/limb-by-limb), client/gore/CubeSkin.java.
 * Copyright (C) 2026 sh4de0 and the Limb by Limb contributors.
 * Licensed under the GNU Lesser General Public License, version 3 only (LGPL-3.0-only); see LICENSE_limb_by_limb.
 * Changed here: reads 26.3's box polygons directly (no version shims), one per box kept while the box lives.
 */
package com.jaymoskitchen.client.gore.torn;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.Direction;

/**
 * Where a model's box is in its texture, read from the box itself: each face's corners carry their texture coordinates,
 * which a point anywhere on the face is interpolated from. So it holds for any texture size, mirrored boxes and boxes
 * grown past their texels (an outer layer). The texture's size, which a box does not keep, is the power of two its
 * faces' texel density gives.
 */
final class CubeSkin implements SkinMap {
	private static final Map<ModelPart.Cube, CubeSkin> SKINS = new WeakHashMap<>();

	private final float minX, minY, minZ, maxX, maxY, maxZ;
	private final float textureWidth, textureHeight;
	/** Per face ({@link Direction#ordinal}): u then v, each as texels at the origin and per pixel along x, y and z; null if the box has no such face. */
	private final float[][] faces = new float[6][];

	private CubeSkin(ModelPart.Cube cube) {
		this.minX = cube.minX;
		this.minY = cube.minY;
		this.minZ = cube.minZ;
		this.maxX = cube.maxX;
		this.maxY = cube.maxY;
		this.maxZ = cube.maxZ;
		this.textureWidth = textureSize(cube, 0);
		this.textureHeight = textureSize(cube, 1);
		for (ModelPart.Polygon polygon : cube.polygons) {
			float[][] corners = corners(polygon);
			Direction direction = facing(corners);
			if (direction != null) {
				this.faces[direction.ordinal()] = gradients(corners);
			}
		}
	}

	/** The box's texture map, read once. */
	static CubeSkin of(ModelPart.Cube cube) {
		return SKINS.computeIfAbsent(cube, CubeSkin::new);
	}

	/** A polygon's corners as {x, y, z, u, v} (model pixels; u and v from 0 to 1). */
	private static float[][] corners(ModelPart.Polygon polygon) {
		ModelPart.Vertex[] vertices = polygon.vertices();
		float[][] corners = new float[vertices.length][];
		for (int i = 0; i < vertices.length; i++) {
			ModelPart.Vertex v = vertices[i];
			corners[i] = new float[] {v.x(), v.y(), v.z(), v.u(), v.v()};
		}
		return corners;
	}

	/** Which face of the box the corners are, by the plane they lie in (y down: DOWN is at the box's least y, as the game's box names them). */
	private Direction facing(float[][] v) {
		if (v.length < 3) {
			return null;
		}
		if (same(v, 0)) {
			return Math.abs(v[0][0] - this.minX) < Math.abs(v[0][0] - this.maxX) ? Direction.WEST : Direction.EAST;
		}
		if (same(v, 1)) {
			return Math.abs(v[0][1] - this.minY) < Math.abs(v[0][1] - this.maxY) ? Direction.DOWN : Direction.UP;
		}
		if (same(v, 2)) {
			return Math.abs(v[0][2] - this.minZ) < Math.abs(v[0][2] - this.maxZ) ? Direction.NORTH : Direction.SOUTH;
		}
		return null;
	}

	private static boolean same(float[][] corners, int axis) {
		for (float[] corner : corners) {
			if (Math.abs(corner[axis] - corners[0][axis]) > 1.0E-4F) {
				return false;
			}
		}
		return true;
	}

	/** The face's texels as affine functions of x, y, z: from its first corner along its two edges. */
	private float[] gradients(float[][] v) {
		float[] result = new float[8];
		float[] gradientU = new float[3];
		float[] gradientV = new float[3];
		for (float[] other : new float[][] {v[1], v[v.length - 1]}) {
			for (int axis = 0; axis < 3; axis++) {
				float along = other[axis] - v[0][axis];
				if (Math.abs(along) < 1.0E-5F) {
					continue;
				}
				gradientU[axis] = (other[3] - v[0][3]) * this.textureWidth / along;
				gradientV[axis] = (other[4] - v[0][4]) * this.textureHeight / along;
			}
		}
		result[0] = v[0][3] * this.textureWidth - gradientU[0] * v[0][0] - gradientU[1] * v[0][1] - gradientU[2] * v[0][2];
		result[4] = v[0][4] * this.textureHeight - gradientV[0] * v[0][0] - gradientV[1] * v[0][1] - gradientV[2] * v[0][2];
		System.arraycopy(gradientU, 0, result, 1, 3);
		System.arraycopy(gradientV, 0, result, 5, 3);
		return result;
	}

	/**
	 * The texture's width ({@code uv} 0) or height (1), in texels: the longest edge's extent in pixels over its extent in
	 * texture coordinates, a texel a pixel, rounded to a power of two (a grown box's faces are a little bigger than their
	 * texels, the least so on its longest edge).
	 */
	private static float textureSize(ModelPart.Cube cube, int uv) {
		float longest = 0.0F;
		float size = 64.0F;
		for (ModelPart.Polygon polygon : cube.polygons) {
			float[][] v = corners(polygon);
			for (int i = 0; i < v.length; i++) {
				float[] a = v[i];
				float[] b = v[(i + 1) % v.length];
				float texture = Math.abs(b[3 + uv] - a[3 + uv]);
				if (texture <= longest) {
					continue;
				}
				longest = texture;
				size = (float) Math.sqrt(square(b[0] - a[0]) + square(b[1] - a[1]) + square(b[2] - a[2])) / texture;
			}
		}
		if (size < 1.0F) {
			return 64.0F;
		}
		return (float) Math.pow(2.0, Math.round(Math.log(size) / Math.log(2.0)));
	}

	private static float square(float value) {
		return value * value;
	}

	@Override
	public float[] uv(Direction direction, float x, float y, float z) {
		float[] face = this.faces[direction.ordinal()];
		if (face == null) {
			face = firstFace();
		}
		return new float[] {face[0] + face[1] * x + face[2] * y + face[3] * z, face[4] + face[5] * x + face[6] * y + face[7] * z};
	}

	/** A box without the face asked for (a flat one) shows another's texels. */
	private float[] firstFace() {
		for (float[] face : this.faces) {
			if (face != null) {
				return face;
			}
		}
		return new float[8];
	}

	@Override
	public float minX() {
		return this.minX;
	}

	@Override
	public float minY() {
		return this.minY;
	}

	@Override
	public float minZ() {
		return this.minZ;
	}

	@Override
	public float maxX() {
		return this.maxX;
	}

	@Override
	public float maxY() {
		return this.maxY;
	}

	@Override
	public float maxZ() {
		return this.maxZ;
	}

	@Override
	public float textureWidth() {
		return this.textureWidth;
	}

	@Override
	public float textureHeight() {
		return this.textureHeight;
	}
}
