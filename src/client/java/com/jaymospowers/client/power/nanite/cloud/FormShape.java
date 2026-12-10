package com.jaymospowers.client.power.nanite.cloud;

import java.util.Arrays;
import java.util.Comparator;
import org.jspecify.annotations.Nullable;

/**
 * The spots a form wants cubes in, in the form's own space (blocks):
 * x = the body's left, y = up, z = forward, origin at the feet.
 * Spots are ranked top to bottom (or front to back) so the head end of the body fills that end of the shape.
 */
public final class FormShape {
	public static final int STATIC = 0;
	public static final int LEFT_PADDLE = 1;
	public static final int RIGHT_PADDLE = 2;

	public final int count;
	public final float[] spots;          // x, y, z per spot
	public final float half;             // half size of every cube in this shape
	public final int[] group;            // what moves with what (paddles)
	public final int @Nullable [] colors; // 6 face colors per spot (block form), or null to keep body colors
	public final int[] sorted;           // spot numbers, highest first
	public final float hideX;
	public final float hideY;
	public final float hideZ;
	public final boolean turnsWithBody;  // rotate with the body's facing
	public final boolean tiltsWithLook;  // also tilt with looking up and down (glider)
	public final boolean headFirst;      // spots ranked front-to-back instead of top-to-bottom (head at the nose)
	/** Each spot's own half size (x, y, z), or null when every cube is {@link #half}. */
	public final float @Nullable [] halves;
	/** Each spot's own turn in form space (a quaternion x, y, z, w), or null when every cube lines up with the form. */
	public final float @Nullable [] turns;

	FormShape(
		final float[] spots, final float half, final int[] group, final int @Nullable [] colors,
		final float hideX, final float hideY, final float hideZ, final boolean turnsWithBody, final boolean tiltsWithLook,
		final boolean headFirst
	) {
		this(spots, half, group, colors, hideX, hideY, hideZ, turnsWithBody, tiltsWithLook, headFirst, null, null);
	}

	FormShape(
		final float[] spots, final float half, final int[] group, final int @Nullable [] colors,
		final float hideX, final float hideY, final float hideZ, final boolean turnsWithBody, final boolean tiltsWithLook,
		final boolean headFirst, final float @Nullable [] halves, final float @Nullable [] turns
	) {
		this.halves = halves;
		this.turns = turns;
		this.count = spots.length / 3;
		this.spots = spots;
		this.half = half;
		this.group = group;
		this.colors = colors;
		this.hideX = hideX;
		this.hideY = hideY;
		this.hideZ = hideZ;
		this.turnsWithBody = turnsWithBody;
		this.tiltsWithLook = tiltsWithLook;
		this.headFirst = headFirst;
		final Integer[] order = new Integer[this.count];
		for (int i = 0; i < this.count; i++) {
			order[i] = i;
		}
		final int axis = headFirst ? 2 : 1;
		Arrays.sort(order, Comparator.comparingDouble((Integer i) -> -spots[i * 3 + axis]).thenComparingInt(i -> i));
		this.sorted = new int[this.count];
		for (int i = 0; i < this.count; i++) {
			this.sorted[i] = order[i];
		}
	}
}
