package com.jaymoskitchen.client.corpse;

import com.jaymoskitchen.corpse.Wear;

/**
 * How a rotting body's skin is painted ({@link Dressed}), stage by stage, after the way Red Dead Redemption 2's dead go over
 * ten days (Andy, 2026-12-31: "We have a bit but it isnt as cohesive as it should be"): pale, then sores that open on the
 * belly and spread out to the limbs, hands and feet last; the skin between them drying to hide; the skull showing first;
 * then bone, with shreds of that hide on it, which is how the skeleton left behind begins. All of it grows out of the same
 * patches, so each stage opens where the last one was.
 *
 * <p>Clothes, hair and a face drawn over the skin go their own way ({@link Coat}): clothes stain through over the sores and
 * wear into holes, hair comes out in patches, eyes sink to dark sockets. Works on plain pixels (ARGB), knowing nothing of the
 * game, so the stages can be looked at without it.
 */
final class RotPaint {
	/** What is being painted: skin (or a whole beast's hide), or something drawn over it. */
	enum Coat {
		SKIN, CLOTH, HAIR, FACE
	}

	/** Where on the body a pixel is, as {@link Regions} marks it; {@link #COVER} is added on a second layer of the same skin (a jacket, a sleeve), {@link #EYE} where a person's skull has its sockets. */
	static final int ANY = 0, HEAD = 1, LIMB = 2, TRUNK = 3, COVER = 4, EYE = 8;

	/** Each pixel's place on the body: which part, and how far from where its sores open first (0) it is (1 the last to go). */
	static final class Regions {
		final byte[] part;
		final float[] far;

		Regions(int size) {
			this.part = new byte[size];
			this.far = new float[size];
		}
	}

	/**
	 * Share of the skin the sores cover at each dark level, and the skin bared to the bone at each bare level (the last leaves
	 * shreds); of a body that dried, only the skull goes that fast, and the hide clings on elsewhere over the ribs.
	 */
	private static final float[] SORES = {0.0F, 0.17F, 0.31F, 0.43F, 0.54F}, BARED = {0.0F, 0.2F, 0.42F, 0.66F, 0.9F},
		BARED_DRY = {0.0F, 0.06F, 0.16F, 0.3F, 0.46F};
	/** How much sooner than the patches alone say the belly and the skull go, and how much later a hand or a foot. */
	private static final float BELLY_SOONER = 0.44F, SKULL_SOONER = 0.2F, FACE_LATER = 0.08F, LIMB_LATER = 0.06F, HAND_LATER = 0.24F;
	/** Round a sore a wet, raw rim; inside it dead flesh, going black; deep in the belly's, the wet red of the inside. */
	private static final float RIM = 0.055F, DEEP = 0.14F, OPEN = 0.2F;
	private static final int RAW = 0x7A241E, DEAD = 0x3B2119, BLACK = 0x1D1310, WET = 0x661616;
	/** The skin's own turn as it dies: a bruised, greenish grey. */
	private static final int BRUISE = 0x6C6F58;
	private static final float GREY_MOST = 0.8F, BRUISE_SHARE = 0.13F;
	/** Hide dried on the bones, its lighter sinews, and how much of the skin is that by the last bare level. */
	private static final int HIDE = 0x4E4034, SINEW = 0x85786A;
	private static final float HIDE_MOST = 0.88F;
	/** From this dark level on, a bared body dried there; before it, something ate it and what's round the bone is raw. */
	private static final int DRIED_AT = 3;
	private static final int BONE = 0xE6DFCB, OLD_BONE = 0xC9BC9E, SOCKET = 0x17100D, STAIN = 0x2C1711, CHARCOAL = 0x1A1512, ICE = 0xD2EEFF;
	private static final float GRAIN = 0.12F, ICE_SHARE = 0.7F, STAIN_SHARE = 0.72F, STAIN_WIDER = 0.07F;
	/** On a dried trunk a rib shows through every this many pixels along it, from this bare level. */
	private static final int RIB_EVERY = 3, RIBS_AT = 2;
	/** Clothes wear through over this share of what's bared under them. */
	private static final float HOLES = 0.6F;
	private static final float[] CHAR_SHARE = {0.25F, 0.5F, 0.75F, 0.9F};
	/** Patches this many pixels across (on a 64-pixel skin), with a finer noise for a ragged edge. */
	private static final int BLOTCH = 6, RAGGED = 2;
	private static final float RAGGED_SHARE = 0.3F, NOISE_MIDDLE = 0.47F, NOISE_SPREAD = 1.9F;

	private RotPaint() {
	}

	/** Paints {@code wear} ({@link Wear#PAINT_MASK}) onto {@code pixels}, {@code width} across; {@code regions} null when the body's parts aren't known; {@code eaten}: something bared the bone, not the rot. */
	static void weather(int[] pixels, int width, Regions regions, int wear, Coat coat, boolean eaten) {
		int charred = Wear.get(wear, Wear.CHAR), dark = Math.min(Wear.get(wear, Wear.DARK), Wear.LEVELS);
		int bare = Math.min(Wear.get(wear, Wear.BARE), Wear.LEVELS), grey = Wear.get(wear, Wear.GREY);
		boolean frozen = Wear.frozen(wear), dried = dark >= DRIED_AT;
		for (int i = 0; i < pixels.length; i++) {
			int argb = pixels[i], alpha = argb >>> 24;
			if (alpha == 0) {
				continue;
			}
			int x = i % width, y = i / width;
			int part = regions == null ? ANY : regions.part[i] & 3;
			Coat as = coat == Coat.SKIN && regions != null && (regions.part[i] & COVER) != 0 ? part == HEAD ? Coat.HAIR : Coat.CLOTH : coat;
			float cell = when(x, y, part, regions == null ? 0.0F : regions.far[i]);
			float bared = BARED[bare];
			if (as == Coat.HAIR && bare > 0 && (bare >= Wear.LEVELS || cell < bared + STAIN_WIDER)
				|| as == Coat.CLOTH && bare > 0 && cell < bared * HOLES) {
				// come away: what's under it shows
				pixels[i] = 0;
				continue;
			}
			float[] c = {argb >> 16 & 0xFF, argb >> 8 & 0xFF, argb & 0xFF};
			float lum = (c[0] * 299 + c[1] * 587 + c[2] * 114) / 1000.0F, shade = 0.75F + 0.25F * lum / 255.0F;
			if (grey > 0) {
				float k = GREY_MOST * grey / Wear.LEVELS * (as == Coat.CLOTH ? 0.45F : 1.0F);
				for (int n = 0; n < 3; n++) {
					c[n] += (lum - c[n]) * k;
				}
			}
			switch (as) {
				case SKIN -> {
					if (bare > 0 && regions != null && (regions.part[i] & EYE) != 0) {
						toward(c, SOCKET, 1.0F, 1.0F);
					} else {
						skin(c, x, y, part, cell, shade, dark, bare, dried, eaten);
					}
				}
				case CLOTH -> {
					if (dark > 0 && cell < SORES[dark] + STAIN_WIDER) {
						toward(c, STAIN, shade, cell < SORES[dark] - RIM ? STAIN_SHARE : STAIN_SHARE * 0.6F);
					}
				}
				case HAIR -> {
					if (dark > 0) {
						toward(c, HIDE, shade, 0.08F * dark);
					}
				}
				case FACE -> {
					if (bare > 0 || dark >= DRIED_AT) {
						toward(c, SOCKET, 1.0F, bare > 0 ? 1.0F : 0.6F);
					}
				}
			}
			if (charred > 0) {
				toward(c, CHARCOAL, shade, Math.min(1.0F, CHAR_SHARE[Math.min(charred, Wear.LEVELS) - 1] + (hash(x, y, 8) % 7 - 3) * 0.02F));
			}
			if (frozen) {
				toward(c, ICE, shade, ICE_SHARE);
			}
			pixels[i] = alpha << 24 | channel(c[0]) << 16 | channel(c[1]) << 8 | channel(c[2]);
		}
	}

	private static void skin(float[] c, int x, int y, int part, float cell, float shade, int dark, int bare, boolean dried, boolean eaten) {
		if (dark > 0) {
			toward(c, BRUISE, shade, BRUISE_SHARE * dark);
			float depth = SORES[dark] - cell;
			if (depth > 0.0F) {
				if (depth < RIM) {
					toward(c, RAW, shade, 0.85F);
				} else if (part == TRUNK && depth > OPEN && bare == 0) {
					toward(c, hash(x, y / 2, 31) % 4 == 0 ? BLACK : WET, shade, 0.92F);
				} else {
					toward(c, depth > DEEP ? BLACK : DEAD, shade, 0.88F);
				}
			}
		}
		if (bare == 0) {
			return;
		}
		if (dried) {
			// the skin that's left has dried onto what's under it, drawn into long sinews
			toward(c, hash(x, y / 5, 33) % 3 == 0 ? SINEW : HIDE, shade, HIDE_MOST * Math.min(1.0F, (bare + 1) / (float) Wear.LEVELS));
		}
		// the skull shows first; ribs under the hide of the trunk; the rest of it clings
		float past = part == HEAD ? cell - FACE_LATER - SKULL_SOONER - BARED[bare] : cell - (dried && !eaten && part != ANY ? BARED_DRY : BARED)[bare];
		if (dried && part == TRUNK && bare >= RIBS_AT && y % RIB_EVERY == 0 && hash(x / 3, y, 35) % 5 != 0) {
			past = Math.min(past, -RIM);
		}
		if (past < 0.0F) {
			float grain = 1.0F - GRAIN * (hash(x, y, 12) % 5) / 4.0F;
			toward(c, dried ? OLD_BONE : BONE, shade * grain, 1.0F);
		} else if (past < RIM || !dried && bare >= Wear.LEVELS) {
			toward(c, dried ? BLACK : RAW, shade, dried ? 0.7F : 1.0F);
		}
	}

	/**
	 * The scraps left on bare bones ({@link Wear#SCRAPS}, {@code cover} the share of the bone under them, {@code stain} how far
	 * the rest is stained): raw meat where an eater or a knife left it, or the same dried hide the body had ({@code dry}).
	 */
	static void scraps(int[] pixels, int width, float cover, float stain, boolean dry) {
		for (int i = 0; i < pixels.length; i++) {
			int argb = pixels[i], alpha = argb >>> 24;
			if (alpha == 0) {
				continue;
			}
			int x = i % width, y = i / width;
			float[] c = {argb >> 16 & 0xFF, argb >> 8 & 0xFF, argb & 0xFF};
			float shade = 0.7F + 0.3F * (c[0] * 299 + c[1] * 587 + c[2] * 114) / 1000.0F / 255.0F;
			float cell = patch(x + 31, y + 17);
			if (cell < cover) {
				toward(c, dry ? hash(x, y / 5, 33) % 3 == 0 ? SINEW : HIDE : hash(x, y / 2, 21) % 5 == 0 ? 0x86222A : 0x9E2C30, shade, 1.0F);
			} else if (cell < cover + RIM) {
				toward(c, dry ? BLACK : RAW, shade, dry ? 0.7F : 1.0F);
			} else {
				toward(c, dry ? OLD_BONE : 0x6E2C24, shade, Math.min(1.0F, stain * (dry ? 2.0F : 1.0F) + (hash(x, y, 22) % 5 - 2) * 0.02F));
			}
			pixels[i] = alpha << 24 | channel(c[0]) << 16 | channel(c[1]) << 8 | channel(c[2]);
		}
	}

	/** When a pixel goes, 0 (first) to 1 (last): its patch, sooner or later by where on the body it is. */
	private static float when(int x, int y, int part, float far) {
		float cell = patch(x, y);
		return Math.clamp(switch (part) {
			case TRUNK -> cell - BELLY_SOONER * (1.0F - far);
			case LIMB -> cell + LIMB_LATER + (HAND_LATER - LIMB_LATER) * far;
			case HEAD -> cell + FACE_LATER;
			default -> cell;
		}, 0.0F, 1.0F);
	}

	private static void toward(float[] c, int colour, float shade, float k) {
		c[0] += ((colour >> 16 & 0xFF) * shade - c[0]) * k;
		c[1] += ((colour >> 8 & 0xFF) * shade - c[1]) * k;
		c[2] += ((colour & 0xFF) * shade - c[2]) * k;
	}

	private static int channel(float v) {
		return Math.clamp((int) v, 0, 255);
	}

	private static int hash(int x, int y, int salt) {
		int n = x * 374761393 + y * 668265263 + salt * 1274126177;
		n = (n ^ n >>> 13) * 1274126177;
		return (n ^ n >>> 16) & 0xFFFF;
	}

	/** Soft blobs with a ragged edge, 0 to 1, the same on every copy. */
	static float patch(int x, int y) {
		float v = smooth(x, y, BLOTCH, 7) * (1.0F - RAGGED_SHARE) + smooth(x, y, RAGGED, 13) * RAGGED_SHARE;
		return Math.clamp((v - NOISE_MIDDLE) * NOISE_SPREAD + 0.5F, 0.0F, 1.0F);
	}

	/** Value noise: a random level at each corner of a {@code size}-pixel grid, eased smoothly between them. */
	private static float smooth(int x, int y, int size, int salt) {
		int cx = Math.floorDiv(x, size), cy = Math.floorDiv(y, size);
		float fx = (x - cx * size + 0.5F) / size, fy = (y - cy * size + 0.5F) / size;
		fx = fx * fx * (3.0F - 2.0F * fx);
		fy = fy * fy * (3.0F - 2.0F * fy);
		float a = hash(cx, cy, salt) / 65535.0F, b = hash(cx + 1, cy, salt) / 65535.0F;
		float c = hash(cx, cy + 1, salt) / 65535.0F, d = hash(cx + 1, cy + 1, salt) / 65535.0F;
		float top = a + (b - a) * fx, bottom = c + (d - c) * fx;
		return top + (bottom - top) * fy;
	}
}
