package com.jaymospowers.power.nanite.mob;

import org.jspecify.annotations.Nullable;

/**
 * Colors mixed the way eyes see them, for a nanite sheep's wool (see NaniteAbilities.sheep, and SheepWool in
 * everyone's game). A plain average of red, green and blue washes colors out toward a muddy brown or gray: green and red
 * grass and sand average to mud. Here colors are mixed in OKLab (a color space made so that equal steps look equal), and
 * the mix gets back as much color as the colors had between them, so green and yellow make a clean yellow-green. A vivid
 * color also counts for more than a dull one, so a few flowers in grass still tint it. Brown ground still makes brown wool:
 * that's its real color.
 */
public final class WoolMix {
	/** How much more a vivid color counts than a gray one, per unit of OKLab chroma (which runs from 0 to about 0.3). */
	private static final float VIVID = 5.0F;
	/** At most this much color is put back (where the colors' hues all but cancel out, there's little left to go on). */
	private static final float KEEP_MOST = 3.0F;
	/**
	 * How much the colors must agree before their color is put back: below the first share (of the color they had, left
	 * after mixing), none is (colors across from each other, blue and yellow, mix to a soft gray, not some odd new color);
	 * above the second, all of it is (greens and browns mix to a green, not mud).
	 */
	private static final float AGREE_FROM = 0.3F;
	private static final float AGREE_FULLY = 0.8F;
	/** How close two colors must look to count as the same one, for the most common color (see common). */
	private static final float SAME = 0.09F;

	private float l;
	private float a;
	private float b;
	private float chroma;
	private float weight;
	/** Each color added (L, a, b, its weight), for the most common one. */
	private float[] each = new float[64];
	private int count;

	/** Adds a color (0xRRGGBB, or with alpha: a mostly see-through one is left out). */
	public void add(final int argb) {
		this.add(argb, 1.0F);
	}

	/** Adds a color counting for this much (before its vividness counts too). */
	public void add(final int argb, final float importance) {
		if (argb == 0 || (argb >>> 24) != 0 && (argb >>> 24) < 128 || importance <= 0.0F) {
			return;
		}
		final float[] lab = lab(argb);
		final float c = (float) Math.sqrt(lab[1] * lab[1] + lab[2] * lab[2]);
		final float w = importance * (1.0F + VIVID * c);
		this.l += lab[0] * w;
		this.a += lab[1] * w;
		this.b += lab[2] * w;
		this.chroma += c * w;
		this.weight += w;
		if (this.count * 4 + 4 > this.each.length) {
			this.each = java.util.Arrays.copyOf(this.each, this.each.length * 2);
		}
		this.each[this.count * 4] = lab[0];
		this.each[this.count * 4 + 1] = lab[1];
		this.each[this.count * 4 + 2] = lab[2];
		this.each[this.count * 4 + 3] = w;
		this.count++;
	}

	public boolean isEmpty() {
		return this.weight <= 0.0F;
	}

	/** The mix, in OKLab (lightness, a, b), or null if nothing was added. */
	public float @Nullable [] lab() {
		if (this.weight <= 0.0F) {
			return null;
		}
		final float lightness = this.l / this.weight;
		float aa = this.a / this.weight;
		float bb = this.b / this.weight;
		final float had = this.chroma / this.weight;
		final float left = (float) Math.sqrt(aa * aa + bb * bb);
		if (left > 1.0E-4F && had > left) {
			// the color the averaging washed out, put back: all of it where the colors agree, none where they cancel out
			final float agree = left / had;
			final float t = Math.max(0.0F, Math.min(1.0F, (agree - AGREE_FROM) / (AGREE_FULLY - AGREE_FROM)));
			final float back = agree + (1.0F - agree) * t * t * (3.0F - 2.0F * t);
			final float keep = Math.min(had * back / left, KEEP_MOST);
			aa *= keep;
			bb *= keep;
		}
		return new float[] {lightness, aa, bb};
	}

	/**
	 * The most common color among those added (OKLab), or null if none were: the colors that look much the same as the
	 * one with the most like it round it, averaged. For blending in (a hiding sheep matches the grass it's in, not the
	 * grass and the flowers mixed).
	 */
	public float @Nullable [] common() {
		if (this.count == 0) {
			return null;
		}
		int best = 0;
		float bestNear = -1.0F;
		for (int i = 0; i < this.count; i++) {
			float near = 0.0F;
			for (int j = 0; j < this.count; j++) {
				if (close(i, j)) {
					near += this.each[j * 4 + 3];
				}
			}
			if (near > bestNear) {
				bestNear = near;
				best = i;
			}
		}
		float l = 0.0F;
		float a = 0.0F;
		float b = 0.0F;
		float w = 0.0F;
		for (int j = 0; j < this.count; j++) {
			if (close(best, j)) {
				final float weight = this.each[j * 4 + 3];
				l += this.each[j * 4] * weight;
				a += this.each[j * 4 + 1] * weight;
				b += this.each[j * 4 + 2] * weight;
				w += weight;
			}
		}
		return new float[] {l / w, a / w, b / w};
	}

	private boolean close(final int i, final int j) {
		final float dl = this.each[i * 4] - this.each[j * 4];
		final float da = this.each[i * 4 + 1] - this.each[j * 4 + 1];
		final float db = this.each[i * 4 + 2] - this.each[j * 4 + 2];
		return dl * dl + da * da + db * db < SAME * SAME;
	}

	/** The mix as a color (0xRRGGBB), or -1 if nothing was added. */
	public int rgb() {
		final float[] lab = this.lab();
		return lab == null ? -1 : rgb(lab);
	}

	/** A color (0xRRGGBB; any alpha is ignored) in OKLab: lightness, a (green to red), b (blue to yellow). */
	public static float[] lab(final int rgb) {
		final double r = linear(((rgb >> 16) & 0xFF) / 255.0);
		final double g = linear(((rgb >> 8) & 0xFF) / 255.0);
		final double bl = linear((rgb & 0xFF) / 255.0);
		final double lc = Math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * bl);
		final double mc = Math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * bl);
		final double sc = Math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * bl);
		return new float[] {
			(float) (0.2104542553 * lc + 0.7936177850 * mc - 0.0040720468 * sc),
			(float) (1.9779984951 * lc - 2.4285922050 * mc + 0.4505937099 * sc),
			(float) (0.0259040371 * lc + 0.7827717662 * mc - 0.8086757660 * sc)};
	}

	/** An OKLab color back to 0xRRGGBB (anything past what a screen can show is brought back inside). */
	public static int rgb(final float[] lab) {
		final double lc = lab[0] + 0.3963377774 * lab[1] + 0.2158037573 * lab[2];
		final double mc = lab[0] - 0.1055613458 * lab[1] - 0.0638541728 * lab[2];
		final double sc = lab[0] - 0.0894841775 * lab[1] - 1.2914855480 * lab[2];
		final double l3 = lc * lc * lc;
		final double m3 = mc * mc * mc;
		final double s3 = sc * sc * sc;
		final double r = 4.0767416621 * l3 - 3.3077115913 * m3 + 0.2309699292 * s3;
		final double g = -1.2684380046 * l3 + 2.6097574011 * m3 - 0.3413193965 * s3;
		final double bl = -0.0041960863 * l3 - 0.7034186147 * m3 + 1.7076147010 * s3;
		return channel(r) << 16 | channel(g) << 8 | channel(bl);
	}

	/** How far apart two OKLab colors look. */
	public static float distance(final float[] one, final float[] two) {
		final float dl = one[0] - two[0];
		final float da = one[1] - two[1];
		final float db = one[2] - two[2];
		return dl * dl + da * da + db * db;
	}

	private static double linear(final double c) {
		return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
	}

	private static int channel(final double linear) {
		final double c = Math.max(0.0, Math.min(1.0, linear));
		final double s = c <= 0.0031308 ? c * 12.92 : 1.055 * Math.pow(c, 1.0 / 2.4) - 0.055;
		return (int) Math.round(Math.max(0.0, Math.min(1.0, s)) * 255.0);
	}
}
