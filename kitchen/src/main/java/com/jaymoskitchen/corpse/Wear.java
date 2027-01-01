package com.jaymoskitchen.corpse;

/**
 * How a body has weathered, packed into one synced number ({@link CorpseEntity#wear}) so clients can paint it: charred
 * by fire, blotched dark and then bare to the bone by rot, greyed by age, sunk into the ground, frozen into an ice
 * statue, squashed flat, fading away, or its rods fallen free. Painted levels run 0 (none) to {@link #LEVELS}.
 */
public final class Wear {
	/** The most any painted stage goes to (0 is none). */
	public static final int LEVELS = 4;
	/** Where each field sits in the number: three bits each, except the sink (seven, a percentage) and the flags (one). */
	public static final int CHAR = 0, DARK = 3, BARE = 6, GREY = 9, FROZEN_BIT = 12, FADING_BIT = 13, FADE = 14, CRUSHED_BIT = 17,
		STRUNG_BIT = 18, SINK = 19;
	/** A blaze's or a breeze's rods fell free as it died ({@link RodFall}): it's drawn without them. After the sink's seven bits. */
	public static final int RODS_GONE_BIT = 26;
	/** Bones left lying where a body was (butchered, rotted or eaten to the bone, or burned out): a skeleton's remains. */
	public static final int FRAME_BIT = 27;
	/**
	 * Remains still with flesh on them ({@link #FRAME_BIT}): scraps of meat and blood on the bones, 0 (clean) to
	 * {@link #SCRAPS_MOST}, bleaching away as they lie ({@code Decay}). Three bits after the frame's.
	 */
	public static final int SCRAPS = 28;
	public static final int SCRAPS_MOST = 3;
	/** Remains whose flesh dried on them as they rotted, not fresh from an eater or the butcher: their scraps are drawn as old hide, not raw meat. */
	public static final int DRY_BIT = 31;
	/** The painted stages' bits together (char, dark, bare, grey, frozen): what changes a body's skin. */
	public static final int PAINT_MASK = (1 << 13) - 1;
	/** Steps a fading body goes through before it is gone (a part at a time), and a full sink (percent). */
	public static final int FADE_STEPS = 6, SINK_PERCENT = 100;
	/** The most a body sinks into the ground (blocks) when its sink is full. */
	public static final float SINK_BLOCKS = 0.3F;

	/**
	 * Shares of a body's rot at which its belly begins to swell, is tightest, bursts (as its first sores open, {@code Decay}'s
	 * dark stage) and has gone flat again.
	 */
	public static final float SWELL_FROM = 0.12F, SWELL_FULL = 0.36F, BURST_AT = 0.4F, SWELL_TO = 0.52F;
	/** Shares of its rot over which what's left dries and shrinks onto the bones, till only they are left. */
	public static final float DRY_FROM = 0.62F, DRY_TO = 0.95F;

	private Wear() {
	}

	/** How swollen a body is at this share of its rot: 0 (not at all) to 1 (about to burst). */
	public static float swelling(float rot) {
		return rot < BURST_AT ? ease((rot - SWELL_FROM) / (SWELL_FULL - SWELL_FROM)) : 1.0F - ease((rot - BURST_AT) / (SWELL_TO - BURST_AT));
	}

	/** How far a body has dried out at this share of its rot: 0 (not at all) to 1 (hide on bones). */
	public static float drying(float rot) {
		return ease((rot - DRY_FROM) / (DRY_TO - DRY_FROM));
	}

	private static float ease(float t) {
		float x = Math.clamp(t, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}

	private static int mask(int shift) {
		return shift == SINK ? 0x7F : 0x7;
	}

	public static int get(int wear, int shift) {
		return wear >> shift & mask(shift);
	}

	public static int with(int wear, int shift, int value) {
		return wear & ~(mask(shift) << shift) | (value & mask(shift)) << shift;
	}

	public static boolean flag(int wear, int bit) {
		return (wear >> bit & 1) != 0;
	}

	public static int withFlag(int wear, int bit, boolean on) {
		return on ? wear | 1 << bit : wear & ~(1 << bit);
	}

	public static boolean frozen(int wear) {
		return flag(wear, FROZEN_BIT);
	}

	public static boolean fading(int wear) {
		return flag(wear, FADING_BIT);
	}

	public static boolean crushed(int wear) {
		return flag(wear, CRUSHED_BIT);
	}

	/** How far down it has sunk, 0 to 1. */
	public static float sunk(int wear) {
		return get(wear, SINK) / (float) SINK_PERCENT;
	}

	/**
	 * The parts a fading body has lost by now (as {@code CorpseEntity#PART_} bits, the way a body's missing parts are): its
	 * legs first, then its arms, then its head.
	 */
	public static int hidden(int wear) {
		int rods = flag(wear, RODS_GONE_BIT) ? CorpseEntity.PART_RODS : 0;
		if (!fading(wear)) {
			return rods;
		}
		int step = get(wear, FADE);
		int parts = 0;
		int[] order = {CorpseEntity.PART_RIGHT_LEG, CorpseEntity.PART_LEFT_LEG, CorpseEntity.PART_RIGHT_ARM, CorpseEntity.PART_LEFT_ARM, CorpseEntity.PART_HEAD};
		for (int i = 0; i < order.length && i < step; i++) {
			parts |= order[i];
		}
		return parts | rods;
	}
}
