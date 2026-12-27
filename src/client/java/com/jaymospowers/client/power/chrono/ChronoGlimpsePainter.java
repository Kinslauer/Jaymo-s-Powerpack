package com.jaymospowers.client.power.chrono;

import com.jaymospowers.power.chrono.ChronoGlimpse;
import com.jaymospowers.power.chrono.ChronoGlimpse.View;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.MapColor;

/**
 * Paints a {@link View} as someone coming out there would see it: a ray for each pixel walked through the columns, the top
 * and sides of what it meets shaded and lost in the place's own fog. Pure arithmetic, so it runs off the game's thread.
 */
final class ChronoGlimpsePainter {
	/** The eye: how far behind the landing and how high over it (blocks); how wide it sees (the tangent of half of it). */
	private static final double BACK = 9.0, UP = 4.5, WIDE = 0.95;
	/** How far down it looks at least and at most (radians); from high up, {@link #SHARE} of the way down to the land {@link #AHEAD} blocks on, so the sky stays in it. */
	private static final double LEAST_DOWN = 0.1, MOST_DOWN = 0.4, AHEAD = 34.0, SHARE = 0.55;
	/** Leaves hang this deep under a column's top (blocks). */
	private static final int CROWN = 4;
	/** Where the fog has taken everything (blocks). */
	private static final double FAR = 44.0;

	private ChronoGlimpsePainter() {
	}

	/** {@code w} by {@code h} pixels, rows from the top, opaque ARGB. */
	static int[] paint(View view, int w, int h) {
		int half = ChronoGlimpse.SIZE / 2;
		double yaw = Math.toRadians(view.yaw());
		double fx = -Math.sin(yaw), fz = Math.cos(yaw);
		double ex = half + 0.5 - fx * BACK, ez = half + 0.5 - fz * BACK;
		int land = view.floor(half, half);
		double ey = Math.max(UP, view.top((int)ex, (int)ez) + 2.0);
		double down = Mth.clamp(Math.atan((ey - land) / AHEAD) * SHARE, LEAST_DOWN, MOST_DOWN);
		double cos = Math.cos(down), sin = Math.sin(down);
		int[] pixels = new int[w * h];
		for (int py = 0; py < h; py++) {
			double up = (1.0 - 2.0 * (py + 0.5) / h) * WIDE * h / w;
			double ahead = cos + up * sin, rise = up * cos - sin;
			for (int px = 0; px < w; px++) {
				double side = (2.0 * (px + 0.5) / w - 1.0) * WIDE;
				// (right of the way you face is (-fz, fx))
				double dx = fx * ahead - fz * side, dz = fz * ahead + fx * side;
				double length = Math.sqrt(dx * dx + dz * dz + rise * rise);
				pixels[py * w + px] = 0xFF000000 | ray(view, ex, ey, ez, dx / length, rise / length, dz / length);
			}
		}
		return pixels;
	}

	private static int ray(View view, double ex, double ey, double ez, double dx, double dy, double dz) {
		int i = Mth.floor(ex), j = Mth.floor(ez);
		int si = dx > 0 ? 1 : -1, sj = dz > 0 ? 1 : -1;
		double stepX = Math.abs(1.0 / dx), stepZ = Math.abs(1.0 / dz);
		double nextX = (dx > 0 ? i + 1 - ex : ex - i) * stepX, nextZ = (dz > 0 ? j + 1 - ez : ez - j) * stepZ;
		double t = 0.0;
		float face = 1.0F;
		while (i >= 0 && j >= 0 && i < ChronoGlimpse.SIZE && j < ChronoGlimpse.SIZE) {
			double out = Math.min(nextX, nextZ);
			double in = ey + dy * t, leave = ey + dy * out;
			double top = view.top(i, j) + 1.0, floor = view.floor(i, j) + 1.0;
			// the crown of a tree, with the open air under it
			if (top > floor && in > floor) {
				double under = Math.max(floor, top - CROWN);
				if (in < top && in > under) {
					return lit(view, i, j, false, face, t);
				}
				if (in >= top && leave < top) {
					return lit(view, i, j, false, 1.0F, (top - ey) / dy);
				}
				if (in <= under && leave > under) {
					return lit(view, i, j, false, 0.45F, (under - ey) / dy);
				}
			}
			if (in < floor) {
				return lit(view, i, j, true, face, t);
			}
			if (leave < floor) {
				return lit(view, i, j, true, 1.0F, (floor - ey) / dy);
			}
			t = out;
			if (nextX < nextZ) {
				nextX += stepX;
				i += si;
				face = 0.78F;
			} else {
				nextZ += stepZ;
				j += sj;
				face = 0.62F;
			}
		}
		return mix(view.fog(), view.sky(), (float)Mth.clamp(dy * 2.6, 0.0, 1.0));
	}

	/** A column's colour on a side shaded {@code face}, {@code far} blocks off. */
	private static int lit(View view, int i, int j, boolean ground, float face, double far) {
		int id = view.colour(i, j, ground);
		int rgb = MapColor.byId(id).col;
		// a touch of difference from block to block, or a meadow is one flat green
		int speck = (i * 73856093 ^ j * 19349663) >>> 3 & 7;
		float bright = face * (0.94F + speck * 0.016F) * Mth.lerp(view.light() / 100.0F, 0.5F, 1.0F);
		double fog = Mth.clamp(far / FAR, 0.0, 1.0);
		return mix(scale(rgb, bright), view.fog(), (float)(fog * fog));
	}

	private static int scale(int rgb, float by) {
		return Math.min(255, (int)((rgb >> 16 & 0xFF) * by)) << 16 | Math.min(255, (int)((rgb >> 8 & 0xFF) * by)) << 8
			| Math.min(255, (int)((rgb & 0xFF) * by));
	}

	static int mix(int a, int b, float t) {
		int r = Math.round(Mth.lerp(t, a >> 16 & 0xFF, b >> 16 & 0xFF));
		int g = Math.round(Mth.lerp(t, a >> 8 & 0xFF, b >> 8 & 0xFF));
		int bl = Math.round(Mth.lerp(t, a & 0xFF, b & 0xFF));
		return r << 16 | g << 8 | bl;
	}
}
