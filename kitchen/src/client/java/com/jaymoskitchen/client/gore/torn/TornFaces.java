/*
 * Ported from Limb by Limb (https://github.com/sh4de0/limb-by-limb), client/gore/GoreFaces.java.
 * Copyright (C) 2026 sh4de0 and the Limb by Limb contributors.
 * Licensed under the GNU Lesser General Public License, version 3 only (LGPL-3.0-only); see LICENSE_limb_by_limb.
 * Changed here: the player-skin box map dropped (every box is read from its model), our 128 by 64 sheet, and tints.
 */
package com.jaymoskitchen.client.gore.torn;

import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;

/**
 * The faces of the boxes the torn meshes are made of ({@link TornMesh}): their corners in the order of the game's
 * {@code ModelPart.Cube}, and their texture coordinates, on the body's texture ({@link SkinMap}) or on a patch of a
 * {@link TornTile}. Model pixels, y down; texture coordinates from 0 to 1.
 */
final class TornFaces {
	/** Texels of the sheet per model pixel: twice the skin's, a little finer than the body. */
	static final float TEXELS_PER_PIXEL = 2.0F;

	private TornFaces() {
	}

	/** The four corners of a box's face looking {@code direction}: {x, y, z, u, v}, u and v left to fill. */
	static float[][] corners(Direction direction, float xa, float xb, float ya, float yb, float za, float zb) {
		float[][] positions = switch (direction) {
			case DOWN -> new float[][] {{xb, ya, zb}, {xa, ya, zb}, {xa, ya, za}, {xb, ya, za}};
			case UP -> new float[][] {{xb, yb, za}, {xa, yb, za}, {xa, yb, zb}, {xb, yb, zb}};
			case WEST -> new float[][] {{xa, ya, za}, {xa, ya, zb}, {xa, yb, zb}, {xa, yb, za}};
			case NORTH -> new float[][] {{xb, ya, za}, {xa, ya, za}, {xa, yb, za}, {xb, yb, za}};
			case EAST -> new float[][] {{xb, ya, zb}, {xb, ya, za}, {xb, yb, za}, {xb, yb, zb}};
			case SOUTH -> new float[][] {{xa, ya, zb}, {xb, ya, zb}, {xb, yb, zb}, {xa, yb, zb}};
		};
		float[][] corners = new float[4][];
		for (int i = 0; i < 4; i++) {
			corners[i] = new float[] {positions[i][0], positions[i][1], positions[i][2], 0, 0};
		}
		return corners;
	}

	/**
	 * The skin's texels at each corner, seen from {@code direction}; at height {@code y} if it is a number (a texel row).
	 * <p>
	 * A face seen from another side than its own (the neck's sides, in the chin's texels) shows one row or column of
	 * texels: when that falls on the line between two, each pixel would pick either and the face would flicker in stripes.
	 * It is moved half a texel towards the middle of the box's face.
	 */
	static void skinUv(float[][] corners, SkinMap box, Direction direction, float y) {
		float[][] texels = new float[corners.length][];
		for (int i = 0; i < corners.length; i++) {
			float[] corner = corners[i];
			texels[i] = box.uv(direction, corner[0], Float.isNaN(y) ? corner[1] : y, corner[2]);
		}
		float[] middle = box.uv(direction, (box.minX() + box.maxX()) / 2, (box.minY() + box.maxY()) / 2, (box.minZ() + box.maxZ()) / 2);
		for (int axis = 0; axis < 2; axis++) {
			float value = texels[0][axis];
			boolean single = true;
			for (float[] texel : texels) {
				single &= Math.abs(texel[axis] - value) < 1.0E-4F;
			}
			if (!single || Math.abs(value - Math.round(value)) > 1.0E-4F) {
				continue;
			}
			float nudge = Math.signum(middle[axis] - value) * 0.5F;
			for (float[] texel : texels) {
				texel[axis] = Math.round(value) + nudge;
			}
		}
		for (int i = 0; i < corners.length; i++) {
			corners[i][3] = texels[i][0] / box.textureWidth();
			corners[i][4] = texels[i][1] / box.textureHeight();
		}
	}

	/** A random patch of the tile at the sheet's density (the whole tile for the marrow). */
	static void tileUv(float[][] corners, Direction direction, TornTile tile, RandomSource random) {
		int s = direction.getAxis() == Direction.Axis.X ? 2 : 0;
		int t = direction.getAxis() == Direction.Axis.Y ? 2 : 1;
		float sMin = Float.MAX_VALUE, sMax = -Float.MAX_VALUE, tMin = Float.MAX_VALUE, tMax = -Float.MAX_VALUE;
		for (float[] corner : corners) {
			sMin = Math.min(sMin, corner[s]);
			sMax = Math.max(sMax, corner[s]);
			tMin = Math.min(tMin, corner[t]);
			tMax = Math.max(tMax, corner[t]);
		}
		float texelsS = Math.max((sMax - sMin) * TEXELS_PER_PIXEL, 1.0E-3F);
		float texelsT = Math.max((tMax - tMin) * TEXELS_PER_PIXEL, 1.0E-3F);
		boolean whole = tile == TornTile.MARROW;
		float scaleS = whole ? tile.width() / texelsS : Math.min(1.0F, tile.width() / texelsS);
		float scaleT = whole ? tile.height() / texelsT : Math.min(1.0F, tile.height() / texelsT);
		float offsetS = random.nextFloat() * (tile.width() - texelsS * scaleS);
		float offsetT = random.nextFloat() * (tile.height() - texelsT * scaleT);
		for (float[] corner : corners) {
			float u = tile.u() + offsetS + (corner[s] - sMin) * TEXELS_PER_PIXEL * scaleS;
			float v = tile.v() + offsetT + (corner[t] - tMin) * TEXELS_PER_PIXEL * scaleT;
			corner[3] = u / TornTile.TEXTURE_WIDTH;
			corner[4] = v / TornTile.TEXTURE_HEIGHT;
		}
	}

	/** An opaque grey (ARGB) of {@code shade} (0 to 1). */
	static int grey(float shade) {
		return tinted(shade, 0xFFFFFF);
	}

	/** An opaque colour (ARGB): {@code rgb} at {@code shade} (0 to 1). */
	static int tinted(float shade, int rgb) {
		float s = Math.min(1.0F, Math.max(0.0F, shade));
		int r = Math.round((rgb >> 16 & 0xFF) * s), g = Math.round((rgb >> 8 & 0xFF) * s), b = Math.round((rgb & 0xFF) * s);
		return 0xFF000000 | r << 16 | g << 8 | b;
	}
}
