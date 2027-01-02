package com.jaymoskitchen.pw.client;

import net.minecraft.util.Mth;

/**
 * How a body kneels, built from a leg's two halves ({@link KneeBend}), and how the finishers' keys are read for it: the same as Powers' own.
 * <ul>
 * <li>the <b>knee down</b>: the thigh straight down under the hip (a touch back), the shin flat along the ground behind;</li>
 * <li>the <b>foot planted</b>: the thigh out ahead, the shin straight down to the foot;</li>
 * <li>the hips {@link #SINK} lower than standing: a thigh's length over a shin that lies on the ground, and not in it.</li>
 * </ul>
 */
public final class KneelLegs {
	/** Half a leg, and half of how thick it is (model pixels). */
	private static final float HALF = 6.0F, THICK = 2.0F;
	/** So many blocks is a model pixel of a player. */
	private static final float PIXEL = 0.9375F / 16.0F;
	/** How far the hips drop from standing to kneel (blocks): the thigh stands on a shin that lies flat on the ground. */
	public static final float SINK = (HALF - THICK) * PIXEL;
	/** The knee-down leg as the world sees it: the thigh a touch back from straight down, the knee bent to lay the shin flat. */
	public static final float DOWN_THIGH = 0.06F, DOWN_KNEE = 1.5108F;
	/** The planted leg as the world sees it: the thigh out ahead, its knee as high as a shin is long, and that standing straight. */
	public static final float UP_THIGH = -1.231F, UP_KNEE = 1.231F;
	/** Old-style keys: a leg swung back past this is a knee on the ground; one forward past this is a planted foot. */
	static final float OLD_DOWN_FROM = 0.7F, OLD_DOWN_FULL = 1.3F, OLD_UP_FROM = 0.6F, OLD_UP_FULL = 1.1F;

	private KneelLegs() {
	}

	/**
	 * A kneel read from an old-style key: {@code sink} (blocks), each leg's swing as the world sees it, and how far each
	 * knee bends. {@code down} is how much it's a kneel at all (0: not, the key's own sink and legs).
	 */
	public record Legs(float sink, float right, float left, float rightKnee, float leftKnee, float down) {
	}

	/**
	 * Reads an old-style kneeling key: a leg swung well back ({@code right} or {@code left}, world, radians) is a knee on the
	 * ground; with one there, a leg swung well forward is the planted foot. Both back: on both knees. Anything else (a
	 * stoop, a lunge, astride on both knees) is left as it is.
	 */
	public static Legs remap(float sink, float right, float left) {
		float rd = share(right, OLD_DOWN_FROM, OLD_DOWN_FULL), ld = share(left, OLD_DOWN_FROM, OLD_DOWN_FULL);
		float down = Math.max(rd, ld);
		if (down <= 0.0F) {
			return new Legs(sink, right, left, 0.0F, 0.0F, 0.0F);
		}
		float ru = rd > 0.0F ? 0.0F : share(-right, OLD_UP_FROM, OLD_UP_FULL) * down;
		float lu = ld > 0.0F ? 0.0F : share(-left, OLD_UP_FROM, OLD_UP_FULL) * down;
		float r = Mth.lerp(rd, Mth.lerp(ru, right, UP_THIGH), DOWN_THIGH);
		float l = Mth.lerp(ld, Mth.lerp(lu, left, UP_THIGH), DOWN_THIGH);
		return new Legs(Mth.lerp(down, sink, SINK), r, l, rd * DOWN_KNEE + ru * UP_KNEE, ld * DOWN_KNEE + lu * UP_KNEE, down);
	}

	private static float share(float a, float from, float full) {
		return Mth.clamp((a - from) / (full - from), 0.0F, 1.0F);
	}

	/** What {@link #stance} finds: how high the hips are, and how far ahead of them and how high the right and the left ankle are. */
	public static final int HIP = 0, RIGHT = 1, LEFT = 3, STANCE = 5;
	/** A foot this near to the ground stands on it, and this near to under the hips is under them (model pixels). */
	private static final float STANDS = 0.6F, UNDER = 1.2F;
	/** So far into the ground the edge of a nearly flat sole may go (model pixels): hips a hair lower than standing would fold the knees for it at once. */
	private static final float EDGE = 0.3F;
	/** An old-style key with this sink, or higher, is off the ground (blocks). */
	private static final float LEAPS = -0.2F;

	/**
	 * How a body stands in an old-style key (as {@link #remap} reads it), in model pixels over the ground: no foot is under it, and the
	 * lowest is on it, but for a leap (a body well over where it stands). A lunge lower than its straight legs reach has its knees bent for it ({@link #solve}).
	 */
	public static float[] stance(float sink, float right, float left) {
		Legs legs = remap(sink, right, left);
		float[] at = new float[STANCE];
		// (no lower than on a knee)
		at[HIP] = Math.max(HALF + THICK, 2.0F * HALF - legs.sink() / PIXEL);
		float over = Math.min(foot(at, RIGHT, legs.right(), legs.right() + legs.rightKnee()), foot(at, LEFT, legs.left(), legs.left() + legs.leftKnee()));
		if (over > 0.0F && sink > LEAPS) {
			at[HIP] -= over;
			at[RIGHT + 1] -= over;
			at[LEFT + 1] -= over;
		}
		return at;
	}

	/** One ankle of {@link #stance}; how far its foot is off the ground. */
	private static float foot(float[] at, int leg, float thigh, float shin) {
		float ahead = -HALF * (Mth.sin(thigh) + Mth.sin(shin)), lies = THICK * Mth.abs(Mth.sin(shin));
		float over = at[HIP] - HALF * (Mth.cos(thigh) + Mth.cos(shin)) - lies;
		if (over > STANDS) {
			at[leg] = ahead;
			at[leg + 1] = over + lies;
			return over;
		}
		at[leg] = Mth.abs(ahead) < UNDER ? 0.0F : ahead;
		at[leg + 1] = shin > 1.0F ? lies : 0.0F;
		return 0.0F;
	}

	/**
	 * The leg that has its ankle {@code ahead} of a hip at {@code hip} and {@code high} over the ground (model pixels): its thigh as the world sees
	 * it into {@code into} at {@code at}, and how far its knee is bent after that. The sole's edges stay over the ground,
	 * and {@code lifted} higher.
	 */
	public static void solve(float hip, float ahead, float high, float lifted, float[] into, int at) {
		float shin = 0.0F, thigh = 0.0F;
		for (int i = 0; i < 10; i++) {
			float down = hip - Math.max(high, edge(shin)) - lifted;
			float half = (float) Math.acos(Math.min(1.0F, Mth.sqrt(ahead * ahead + down * down) / (2.0F * HALF)));
			float way = (float) Mth.atan2(-ahead, down);
			thigh = way - half;
			// (half of the way each time: near to straight it would go from one side to the other)
			shin = Mth.lerp(0.5F, shin, way + half);
		}
		into[at] = thigh;
		into[at + 1] = shin - thigh;
	}

	/** How high over the ground the ankle is of a shin turned by {@code shin} (as the world sees it) that stands on the edge of its sole (model pixels). */
	static float edge(float shin) {
		float leans = Mth.abs(Mth.sin(shin));
		return THICK * leans - EDGE * (1.0F - leans);
	}

	/** The blocks the body is lowered by with its hips at {@code hip} ({@link #stance}). */
	public static float sunk(float hip) {
		return (2.0F * HALF - hip) * PIXEL;
	}
}
