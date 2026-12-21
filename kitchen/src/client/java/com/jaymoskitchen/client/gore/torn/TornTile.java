/*
 * Ported from Limb by Limb (https://github.com/sh4de0/limb-by-limb), client/gore/GoreMaterial.java.
 * Copyright (C) 2026 sh4de0 and the Limb by Limb contributors.
 * Licensed under the GNU Lesser General Public License, version 3 only (LGPL-3.0-only); see LICENSE_limb_by_limb.
 * Changed here: our own texture path and a 128 by 64 sheet, with the tiles of what other bodies are made of beside them.
 */
package com.jaymoskitchen.client.gore.torn;

import com.jaymoskitchen.JaymosKitchen;
import net.minecraft.resources.Identifier;

/**
 * The tiles of the torn ends' sheet, {@code textures/entity/gore/torn.png} (128 by 64 texels): on its left half Limb by
 * Limb's gore tiles (its {@code tools/gore_textures.py}), on its right the insides of bodies that aren't flesh, the
 * same tiles Jaymo's Powers' cut faces use (stone, obsidian, iron, copper, slime, magma, snow, wood, spirit, sap).
 */
public enum TornTile {
	FLESH(0, 0, 32, 16),
	FLESH_DARK(32, 0, 32, 16),
	FAT(0, 16, 16, 16),
	SINEW(16, 16, 16, 16),
	BONE(32, 16, 16, 16),
	MARROW(48, 16, 16, 16),
	BLOOD(0, 32, 16, 16),
	CLOT(16, 32, 16, 16),
	WOUND_EDGE(32, 32, 16, 16),
	VERTEBRA(48, 32, 16, 16),
	DISC(0, 48, 16, 16),
	CAVITY(16, 48, 16, 16),
	STONE(64, 0, 16, 16),
	OBSIDIAN(80, 0, 16, 16),
	IRON(96, 0, 16, 16),
	COPPER(112, 0, 16, 16),
	GOO(64, 16, 16, 16),
	MAGMA(80, 16, 16, 16),
	SNOW(96, 16, 16, 16),
	WOOD(112, 16, 16, 16),
	SPIRIT(64, 32, 16, 16),
	SAP(80, 32, 16, 16);

	public static final Identifier TEXTURE = JaymosKitchen.id("textures/entity/gore/torn.png");
	public static final float TEXTURE_WIDTH = 128.0F, TEXTURE_HEIGHT = 64.0F;

	private final int u, v, width, height;

	TornTile(int u, int v, int width, int height) {
		this.u = u;
		this.v = v;
		this.width = width;
		this.height = height;
	}

	/** Left edge of the tile, texels. */
	public int u() {
		return this.u;
	}

	public int v() {
		return this.v;
	}

	public int width() {
		return this.width;
	}

	public int height() {
		return this.height;
	}
}
