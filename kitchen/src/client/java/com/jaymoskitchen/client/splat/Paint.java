package com.jaymoskitchen.client.splat;

import com.jaymoskitchen.KMth;

import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/**
 * How blood is painted into a stain's 16 by 16 pixels ({@link StainSheet}): our own shapes, made for Kitchen after the way
 * Splattered describes its splats (read for the idea only; none of its code or pictures). Coordinates are in pixels
 * across ({@code u}) and up ({@code v}) the side; anything past the edge is lost.
 */
final class Paint {
	private Paint() {
	}

	/**
	 * A splat at {@code cu, cv}: the drop struck sliding {@code vu, vv} along the side and {@code vn} into it, {@code size}
	 * big. The flatter it struck, the longer the blob and the more it throws on ahead; {@code light} leaves out the
	 * smallest bits.
	 */
	static void splat(int slot, float cu, float cv, float vu, float vv, float vn, float size, boolean light, RandomSource random) {
		float slide = Mth.sqrt(vu * vu + vv * vv);
		float du, dv;
		if (slide > 1.0E-4F) {
			du = vu / slide;
			dv = vv / slide;
		} else {
			float angle = random.nextFloat() * Mth.TWO_PI;
			du = Mth.cos(angle);
			dv = Mth.sin(angle);
		}
		float stretch = 1.0F + KMth.clamp(slide / (vn + 0.08F), 0.0F, 2.5F);
		float r = 0.9F + size * 1.6F;
		float a = r * (0.75F + 0.35F * stretch), b = r / (0.8F + 0.2F * stretch);
		float seed = random.nextFloat() * Mth.TWO_PI;
		// the body, a little ahead of where it struck
		float mu = cu + du * a * 0.25F, mv = cv + dv * a * 0.25F;
		blob(slot, mu, mv, du, dv, a, b, 0.85F, seed);
		// lobes round its edge, mostly at the front
		int lobes = 2 + random.nextInt(3);
		for (int i = 0; i < lobes; i++) {
			float turn = (float) random.nextGaussian() * 1.1F;
			float reach = 0.7F + 0.3F * random.nextFloat();
			// on the oval's rim at that turn from its front
			float ahead = Mth.cos(turn) * a * reach, aside = Mth.sin(turn) * b * reach;
			float lr = r * (0.3F + 0.25F * random.nextFloat());
			blob(slot, mu + du * ahead - dv * aside, mv + dv * ahead + du * aside, 1.0F, 0.0F, lr, lr, 0.8F, random.nextFloat() * Mth.TWO_PI);
		}
		// fingers thrown on ahead of a slanting strike
		if (stretch > 1.6F) {
			int fingers = 1 + random.nextInt(2);
			for (int i = 0; i < fingers; i++) {
				float turn = (float) random.nextGaussian() * 0.25F;
				float fu = du * Mth.cos(turn) - dv * Mth.sin(turn), fv = du * Mth.sin(turn) + dv * Mth.cos(turn);
				float length = r * stretch * (0.5F + 0.4F * random.nextFloat());
				blob(slot, mu + fu * (a + length * 0.5F), mv + fv * (a + length * 0.5F), fu, fv, length * 0.5F, 0.55F, 0.75F, 0.0F);
			}
		}
		if (light) {
			return;
		}
		// drops flung on past it
		int flung = 1 + random.nextInt(2 + Math.round(stretch));
		for (int i = 0; i < flung; i++) {
			float far = a * (1.4F + 1.2F * random.nextFloat());
			float aside = (float) random.nextGaussian() * b * 0.8F;
			float sr = 0.45F + 0.45F * random.nextFloat();
			blob(slot, mu + du * far - dv * aside, mv + dv * far + du * aside, 1.0F, 0.0F, sr, sr, 0.7F, 0.0F);
		}
		// the finest specks, any way round
		int specks = random.nextInt(4);
		for (int i = 0; i < specks; i++) {
			float angle = random.nextFloat() * Mth.TWO_PI, far = r * (1.2F + 1.3F * random.nextFloat());
			StainSheet.paint(slot, Mth.floor(cu + Mth.cos(angle) * far), Mth.floor(cv + Mth.sin(angle) * far), 0.5F);
		}
	}

	/**
	 * An oval centred {@code cu, cv}, {@code a} pixels long along {@code du, dv} and {@code b} across, its edge a little
	 * uneven ({@code seed} turns the unevenness), painted {@code amount} thick, softer at the rim.
	 */
	static void blob(int slot, float cu, float cv, float du, float dv, float a, float b, float amount, float seed) {
		a = Math.max(a, 0.5F);
		b = Math.max(b, 0.5F);
		float reach = Math.max(a, b) * 1.25F + 1.0F;
		int x0 = Math.max(0, Mth.floor(cu - reach)), x1 = Math.min(15, Mth.floor(cu + reach));
		int y0 = Math.max(0, Mth.floor(cv - reach)), y1 = Math.min(15, Mth.floor(cv + reach));
		boolean any = false;
		for (int y = y0; y <= y1; y++) {
			for (int x = x0; x <= x1; x++) {
				float pu = x + 0.5F - cu, pv = y + 0.5F - cv;
				float along = (pu * du + pv * dv) / a, across = (-pu * dv + pv * du) / b;
				float q = along * along + across * across;
				float angle = (float) Mth.atan2(across, along);
				float edge = 1.0F + 0.16F * Mth.sin(angle * 3.0F + seed) + 0.09F * Mth.sin(angle * 5.0F + seed * 2.3F);
				if (q < edge) {
					StainSheet.paint(slot, x, y, amount * KMth.clamp((edge - q) * 2.5F + 0.25F, 0.0F, 1.0F));
					any = true;
				}
			}
		}
		if (!any) {
			StainSheet.paint(slot, Mth.floor(cu), Mth.floor(cv), amount * 0.8F);
		}
	}

	/** A run down a wall from {@code cu, cv}, {@code length} pixels, ending in a bead; gives the pixel row it ended at. */
	static float run(int slot, float cu, float cv, int length, RandomSource random) {
		int x = Mth.floor(cu);
		int y = Mth.floor(cv);
		for (int step = 0; step < length; step++) {
			StainSheet.paint(slot, x, y - step, 0.85F - 0.03F * step);
			if (step < 2) {
				StainSheet.paint(slot, x + 1, y - step, 0.5F);
			}
			if (random.nextInt(7) == 0) {
				x += random.nextBoolean() ? 1 : -1;
			}
		}
		int end = y - length;
		StainSheet.paint(slot, x, end, 0.9F);
		StainSheet.paint(slot, x + 1, end, 0.6F);
		StainSheet.paint(slot, x, end - 1, 0.6F);
		return end - 1;
	}

	/** A footprint at {@code cu, cv} pointing {@code fu, fv}: the sole and, ahead of it, the toes. */
	static void print(int slot, float cu, float cv, float fu, float fv, float strength, float size) {
		float length = Mth.sqrt(fu * fu + fv * fv);
		if (length < 1.0E-4F) {
			fu = 0.0F;
			fv = 1.0F;
		} else {
			fu /= length;
			fv /= length;
		}
		blob(slot, cu - fu * 0.6F * size, cv - fv * 0.6F * size, fu, fv, 1.5F * size, 0.85F * size, strength * 0.8F, 1.3F);
		blob(slot, cu + fu * 1.5F * size, cv + fv * 1.5F * size, fu, fv, 0.9F * size, 0.8F * size, strength * 0.65F, 4.1F);
	}
}
