package com.jaymospowers.client;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.util.Mth;

/**
 * (0.21.28) Andy: "the kneel we have on crouch right now needs a revamp too so change them all". Every kneel used to put
 * the leg on the ground as one straight stick: the front one angled half up, the back one stuck out behind, the body sunk
 * between them like a split. Now they all kneel the same, as a body really does, built from the leg's two halves (six
 * pixels each, {@link KneeBend}):
 * <ul>
 * <li>the <b>knee down</b>: the thigh straight down under the hip (a touch back), the shin flat along the ground behind;</li>
 * <li>the <b>foot planted</b>: the thigh out ahead, the shin straight down to the foot;</li>
 * <li>the hips {@link #SINK} lower than standing: a thigh's length over a shin that lies on the ground, and not in it.</li>
 * </ul>
 * Kneeling poses ask for the knees here ({@link #want}) while they animate, and the bends are laid just before the model is
 * drawn ({@link #bend}). Poses keyed in the old way (a front leg about -1.15, a back leg about 1.35) are read through
 * {@link #remap}, so the finishers, the web executions and Gravity's crush all kneel properly too.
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

	/** What each body asked for this frame: right knee, left knee (radians). By render state, so bodies never share. */
	private static final Map<Object, float[]> WANTED = new WeakHashMap<>();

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

	/** How far a body is lowered (blocks) whose legs are {@code w} of the way from standing to these: till the lower one is on the ground, and no further. */
	public static float sink(float w, float rightThigh, float rightKnee, float leftThigh, float leftKnee) {
		return sunk(Math.max(reach(w * rightThigh, w * rightKnee), reach(w * leftThigh, w * leftKnee)));
	}

	/** How far down a leg comes from its hip (model pixels). */
	private static float reach(float thigh, float knee) {
		float shin = thigh + knee;
		return HALF * (Mth.cos(thigh) + Math.max(Mth.cos(shin), 0.0F)) + THICK * Mth.abs(Mth.sin(shin));
	}

	/** The blocks the body is lowered by with its hips at {@code hip} ({@link #stance}). */
	public static float sunk(float hip) {
		return (2.0F * HALF - hip) * PIXEL;
	}

	/** {@code state}'s body wants its knees bent this much this frame (radians; the most asked for counts). */
	public static void want(Object state, float rightKnee, float leftKnee) {
		if (rightKnee <= 0.0F && leftKnee <= 0.0F) {
			return;
		}
		float[] k = WANTED.computeIfAbsent(state, s -> new float[2]);
		k[0] = Math.max(k[0], rightKnee);
		k[1] = Math.max(k[1], leftKnee);
	}

	/** {@code state}'s knees bent just so, {@code w} of the way there from whatever was asked for before. */
	public static void only(Object state, float rightKnee, float leftKnee, float w) {
		float[] k = WANTED.computeIfAbsent(state, s -> new float[2]);
		k[0] = Mth.lerp(w, k[0], rightKnee);
		k[1] = Mth.lerp(w, k[1], leftKnee);
	}

	/** Right before the model is drawn: the knees asked for this frame, bent ({@link KneeBend#restore} once drawn). */
	public static void bend(Model<?> model, Object state) {
		float[] k = WANTED.remove(state);
		if (k == null || !(model instanceof HumanoidModel<?> h)) {
			return;
		}
		if (k[0] > 0.0F) {
			KneeBend.bend(h.rightLeg, k[0]);
		}
		if (k[1] > 0.0F) {
			KneeBend.bend(h.leftLeg, k[1]);
		}
	}
}
