/*
 * Derived from Limb by Limb (https://github.com/sh4de0/limb-by-limb), client/gore/BodyShape.java (its LimbBox).
 * Copyright (C) 2026 sh4de0 and the Limb by Limb contributors.
 * Licensed under the GNU Lesser General Public License, version 3 only (LGPL-3.0-only); see LICENSE_limb_by_limb.
 * Changed here: read from any model's own boxes, the tear set where Jaymo's Powers' healed stumps end, and a neck of its own.
 */
package com.jaymoskitchen.client.gore.torn;

import org.jspecify.annotations.Nullable;

/** The boxes a torn end is cut out of ({@link TornMesh}), in their part's own space (model pixels, y down from its pivot). */
public final class TornShape {
	/**
	 * Where a stump ends, as a share of its limb: Jaymo's Powers' stumps ({@code Dismembered#STUB}), so a torn stump is
	 * as long as the same stump once healed over.
	 */
	public static final float STUB = 0.28F;
	/** A stump or a severed piece is never shorter than this (model pixels). */
	static final float LEAST = 1.5F;

	private TornShape() {
	}

	/**
	 * A limb's box (its outer layer round it, if the body has one, {@code shell} pixels off it): across x from {@code x0}
	 * to {@code x1}, z from {@code z0} to {@code z1}, down from {@code top} (the shoulder or hip) to {@code bottom} (the hand
	 * or foot); it gives way at {@code tear}.
	 */
	public record Limb(float x0, float x1, float z0, float z1, float top, float bottom, float tear, SkinMap skin, @Nullable SkinMap outer,
		float shell) {
		/** A limb read from its box (and its outer layer's). */
		static Limb of(SkinMap skin, @Nullable SkinMap outer) {
			float top = skin.minY(), bottom = skin.maxY();
			// where the game's stump (the limb squashed about its pivot) ends: the pivot's at or above the top, as on a person
			float tear = top <= 0.0F && bottom > 0.0F ? bottom * STUB : top + (bottom - top) * STUB;
			tear = Math.min(bottom - LEAST, Math.max(top + LEAST, tear));
			float shell = outer == null ? 0.0F : Math.min(0.6F, Math.max(0.1F, skin.minX() - outer.minX()));
			return new Limb(skin.minX(), skin.maxX(), skin.minZ(), skin.maxZ(), top, bottom, tear, skin, outer, shell);
		}

		/** Whether the box is big enough to tear (a pixel and a half every way, and long enough for a stump and a piece). */
		boolean tearable() {
			return this.x1 - this.x0 >= 1.0F && this.z1 - this.z0 >= 1.0F && this.bottom - this.top >= LEAST * 2.0F + 0.5F
				&& halves(this.x1 - this.x0) && halves(this.z1 - this.z0);
		}
	}

	/** Whether {@code size} is a whole number of half pixels: the columns a tear is cut in are half a pixel across. */
	static boolean halves(float size) {
		return Math.abs(size * 2.0F - Math.round(size * 2.0F)) < 0.02F;
	}

	/**
	 * A neck: {@code width} across, in the colours of the chin ({@code chin}, the head's box), standing on the torso's top
	 * or hanging under the head, at {@code x}, {@code y}, {@code z} in that part's space.
	 */
	public record Neck(SkinMap chin, float width, float x, float y, float z) {
	}
}
