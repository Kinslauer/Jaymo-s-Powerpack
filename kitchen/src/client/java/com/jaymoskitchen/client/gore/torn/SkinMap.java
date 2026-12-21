/*
 * Ported from Limb by Limb (https://github.com/sh4de0/limb-by-limb), client/gore/SkinMap.java.
 * Copyright (C) 2026 sh4de0 and the Limb by Limb contributors.
 * Licensed under the GNU Lesser General Public License, version 3 only (LGPL-3.0-only); see LICENSE_limb_by_limb.
 * Changed here: moved into Jaymo's Kitchen's own package; otherwise as it was.
 */
package com.jaymoskitchen.client.gore.torn;

import net.minecraft.core.Direction;

/**
 * Where the faces of one of a body's boxes are in its texture (a player's skin, a mob's texture), for the torn meshes cut
 * out of that box ({@link TornMesh}): read from the model's own box ({@link CubeSkin}). Model pixels, y down; texels.
 */
public interface SkinMap {
	float minX();

	float minY();

	float minZ();

	float maxX();

	float maxY();

	float maxZ();

	/** The texture's size in texels. */
	float textureWidth();

	float textureHeight();

	/** Texels of the point x, y, z of the face looking {@code direction}. */
	float[] uv(Direction direction, float x, float y, float z);
}
