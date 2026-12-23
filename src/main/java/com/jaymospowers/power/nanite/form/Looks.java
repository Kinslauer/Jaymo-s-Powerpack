package com.jaymospowers.power.nanite.form;

import net.minecraft.world.entity.player.Player;

/**
 * How your nanite suit looks to everyone, beside its colours (Andy's nanite pick l1): the style of its plates, its chest
 * light, its eyes, the glider's wings, a cape, a pattern of light and a floating companion, as picked on the suit's look
 * screen. They travel as one number ({@link NanoAttachments#LOOKS}), a few bits for each {@link Part}; every part is
 * checked as it's read, so a tampered message only ever gives a look there is, and 0 is the usual look throughout.
 */
public final class Looks {
	private Looks() {
	}

	/** One thing to pick: where its bits are, how many, and how many choices it has. */
	public enum Part {
		STYLE(0, 3, 5), CHEST(3, 3, 6), EYES(6, 3, 5), WINGS(9, 2, 4), CAPE(11, 2, 4), PATTERN(13, 2, 4), COMPANION(15, 2, 4);

		public final int choices;
		private final int shift;
		private final int mask;

		Part(final int shift, final int bits, final int choices) {
			this.shift = shift;
			this.mask = (1 << bits) - 1;
			this.choices = choices;
		}

		/** What a packed look has picked here. */
		public int in(final int packed) {
			final int value = packed >>> this.shift & this.mask;
			return value < this.choices ? value : 0;
		}

		/** The packed look with this picked here instead. */
		public int with(final int packed, final int value) {
			return packed & ~(this.mask << this.shift) | (value >= 0 && value < this.choices ? value : 0) << this.shift;
		}
	}

	/** The plates: the Rig's layered plates (ours, the usual), or the mod's four: close and smooth, thick, scaly, glossy black. */
	public static final int LAYERED = 0, SLEEK = 1, HEAVY = 2, SCALES = 3, SYMBIOTE = 4;
	/** The chest light: its little core, a ring, a triangle, a star, a bar, or none. */
	public static final int CHEST_CORE = 0, CHEST_RING = 1, CHEST_TRIANGLE = 2, CHEST_STAR = 3, CHEST_BAR = 4, CHEST_NONE = 5;
	/** The eyes: the usual slits, round, one band across, angry slants, a T. */
	public static final int EYES_SLITS = 0, EYES_ROUND = 1, EYES_BAND = 2, EYES_ANGRY = 3, EYES_T = 4;
	/** The glider's wings: the usual swept wing (or, with an elytra inside, the elytra's), a bat's, a bird's, a jet's. */
	public static final int WINGS_SWEPT = 0, WINGS_BAT = 1, WINGS_BIRD = 2, WINGS_JET = 3;
	/** A cape of the suit's cubes: none, to the hips, to the calves, or long and split up the middle. */
	public static final int CAPE_NONE = 0, CAPE_SHORT = 1, CAPE_LONG = 2, CAPE_SPLIT = 3;
	/** Lines of the suit's light across its plates: none, circuits, stripes or chevrons. */
	public static final int PATTERN_NONE = 0, PATTERN_CIRCUITS = 1, PATTERN_STRIPES = 2, PATTERN_CHEVRONS = 3;
	/** A cluster of the suit's cubes floating by the shoulder: none, an orb, a ring or a cube. */
	public static final int COMPANION_NONE = 0, COMPANION_ORB = 1, COMPANION_RING = 2, COMPANION_CUBE = 3;

	/** A packed look with every part put right, and nothing in the bits that mean nothing. */
	public static int clean(final int packed) {
		int out = 0;
		for (final Part part : Part.values()) {
			out = part.with(out, part.in(packed));
		}
		return out;
	}

	public static int style(final int packed) {
		return Part.STYLE.in(packed);
	}

	/**
	 * Does this pixel of a face stand on the pattern? {@code x} across it (of {@code wide}) and {@code y} down the limb it's on.
	 * Stripes: a line every {@code gap} rows, all the way round; chevrons: Vs pointing down; circuits: a trace down each face
	 * (two on a wide one, mirrored) that steps toward the middle and back, joined now and then.
	 */
	public static boolean onPattern(final int pattern, final int x, final int y, final int wide, final int gap) {
		final int in = Math.min(x, wide - 1 - x);
		return switch (pattern) {
			case PATTERN_STRIPES -> Math.floorMod(y, gap) == gap / 4;
			case PATTERN_CHEVRONS -> Math.floorMod(y - in, gap + gap / 2) == gap / 2;
			case PATTERN_CIRCUITS -> {
				final boolean wideFace = wide >= 2 * gap;
				final int across = wideFace ? in : x;
				final int near = gap / 4;
				final int far = gap / 2;
				final int row = Math.floorMod(y, 3 * gap);
				if (row == gap || row == 2 * gap + gap / 2) {
					yield across >= near && across <= far; // (the step across, and back)
				}
				if (row > gap && row < 2 * gap + gap / 2) {
					yield across == far || wideFace && row == 2 * gap && across > far; // (the inner run, joined across a wide face)
				}
				yield across == near;
			}
			default -> false;
		};
	}

	/** Is this spot (from the chest light's middle, pixels: across, down) lit in this chest light? */
	public static boolean chestShape(final int chest, final float across, final float down) {
		final float dx = Math.abs(across);
		final float dy = Math.abs(down);
		return switch (chest) {
			case CHEST_RING -> {
				final float r = (float) Math.sqrt(dx * dx + dy * dy);
				yield r > 1.6F && r < 2.9F;
			}
			case CHEST_TRIANGLE -> down <= 1.5F && dx <= 0.5F + (down + 2.5F) * 0.55F;
			case CHEST_STAR -> dx <= 0.5F && dy <= 2.5F || dy <= 0.5F && dx <= 2.5F || dx <= 1.5F && dy <= 1.5F && dx + dy <= 2.0F;
			case CHEST_BAR -> dy <= 0.5F && dx <= 2.5F;
			default -> false;
		};
	}

	/**
	 * Is this spot of the face in the picked eyes? {@code x} across from its middle, {@code y} up from the chin (pixels, negative);
	 * false throughout for the usual slits, which each suit draws its own way.
	 */
	public static boolean eyeShape(final int eyes, final float x, final float y) {
		final float ax = Math.abs(x);
		return switch (eyes) {
			case EYES_ROUND -> ax > 1.0F && ax < 3.0F && y > -4.0F && y < -2.0F;
			case EYES_BAND -> Math.abs(y + 3.5F) < 0.5F && ax < 3.6F;
			// (the inner corners low, the outer ones high)
			case EYES_ANGRY -> ax > 0.8F && ax < 3.3F && Math.abs(y - (-3.4F - 0.55F * (ax - 1.0F))) < 0.55F;
			case EYES_T -> Math.abs(y + 3.5F) < 0.5F && ax < 3.6F || ax < 0.6F && y > -3.5F && y < -1.0F;
			default -> false;
		};
	}

	/**
	 * This player's look (packed), as the world last heard it. Wild nanites dress their host in a suit of their own
	 * (WildSuitLook), so its plates, lights and eyes aren't theirs to pick.
	 */
	public static int of(final Player player) {
		final Integer packed = player.getAttached(NanoAttachments.LOOKS);
		if (packed == null) {
			return 0;
		}
		int look = clean(packed);
		if (look != 0 && com.jaymospowers.power.nanite.wild.WildNanites.wild(player)) {
			for (final Part part : new Part[] {Part.STYLE, Part.CHEST, Part.EYES, Part.PATTERN}) {
				look = part.with(look, 0);
			}
		}
		return look;
	}
}
