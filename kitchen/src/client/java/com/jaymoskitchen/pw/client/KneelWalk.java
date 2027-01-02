package com.jaymoskitchen.pw.client;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The legs of a move that's made of keys in the old way (a sink, and how far each leg is swung: {@link KneelLegs#stance}): planted feet that stay
 * where they are, steps with a foot in the air, and hips that come down to them. Made once for a move; for the finishers (the same as Powers' own).
 */
public final class KneelWalk {
	private static final float STAND = 12.0F;
	/** How high a foot is lifted over a step, for how long the step is, and the most of it; a shorter one it slides, or a kneeling body leaves out (model pixels). */
	private static final float LIFT = 0.6F, LIFT_MOST = 2.5F, STEP = 1.0F, KNEELS = 4.0F;
	/** A way longer than this takes three steps (model pixels). */
	private static final float LONG = 16.0F;
	/** The knees give a little on that way, by so much at the hips and within so long (ticks): on straight legs each foot lifted would fold its knee at once. So high a foot goes (model pixels). */
	private static final float DIPS = 0.3F, DIPS_IN = 3.0F, STRIDE_LIFT = 1.5F;
	/** A step of that way is so many times as long as its share of it (the other foot sets out before this one is down: no knee is quick enough for one after the other), and in this share of it at either end the foot only goes up, or down, as it does in the first so many ticks of a move. */
	private static final float OVERLAPS = 2.3F, EARLY = .12F, ROOTED = 1.5F;
	/** Hips lower than this are a kneel, or as low as one. */
	private static final float CROUCH = 9.0F;
	/** From so many ticks between two keys the feet step one after the other; a step takes this long and a drop of the hips this long at least. */
	private static final float IN_TURN = 5.0F, STEPS = 7.0F, DROPS = 5.0F;
	/** They're done this long after the key they belong to, if there's too little time before it (ticks). */
	private static final float LATE = 0.5F, RESTS = 0.5F;
	/** The legs are the move's own after this (ticks): it sets out from standing, and knees bent before the thighs follow would jump. */
	private static final float SETTLES = 0.75F;
	/** How far a leg reaches from its hip to its ankle (model pixels). */
	private static final float REACH = 12.0F;
	/** So many moments of {@link #all} are a tick, and so many numbers a moment. */
	private static final int FINE = 2, WIDE = KneelLegs.STANCE + 2;
	/** What softens the hips and the knees: the most of so many moments on either side, and the middle of so many more. */
	private static final int NEAR = 1, ROUND = 3;
	/** Knees this near to each other are the same; a knee folds so far from standing in its first moment, quicker and quicker for so many, and no knee folds further (radians). */
	private static final float SAME = 0.01F, QUICK = 0.07F, GATHERS = 3.0F, MOST_FOLD = 3.0F;
	/** How many numbers {@link #legs} writes, and how far a hip is from the middle (model pixels). */
	public static final int LEGS = 16;
	private static final float ASIDE = 1.9F;
	private static final float[] LEG = new float[2];
	private static final Quaternionf TILT = new Quaternionf(), TURN = new Quaternionf(), WAS = new Quaternionf();
	private static final Vector3f AT = new Vector3f();
	/** {@link KneelLegs#stance} and how far each foot is lifted over its step, moment by moment. */
	private final float[] all;
	private final @Nullable Strides strides;

	public KneelWalk(float[] times, float[][] stances) {
		this(times, stances, new float[times.length]);
	}

	/** {@code lunges}: how far ahead of where it stood the body is at each key (model pixels), eased as the keys are. */
	public KneelWalk(float[] times, float[][] stances, float[] lunges) {
		this(times, stances, lunges, null);
	}

	/** {@code strides}: a walk to somewhere and back besides, or null for none. */
	public KneelWalk(float[] times, float[][] stances, float[] lunges, @Nullable Strides strides) {
		this.strides = strides;
		this.all = walk(times, stances, lunges, strides);
	}

	/** {@code far} ahead (model pixels) in strides from tick {@code from} to {@code there}, and back again from {@code leaves} to {@code back}. */
	public record Strides(float far, float from, float there, float leaves, float back) {
		float ahead(float t) {
			return this.far * (PoseBlend.smooth((t - this.from) / (this.there - this.from)) - PoseBlend.smooth((t - this.leaves) / (this.back - this.leaves)));
		}

		private static float dips(float t, float start, float end) {
			float in = Math.min(DIPS_IN, (end - start) * 0.5F);
			return PoseBlend.smooth((t - start) / in) * PoseBlend.smooth((end - t) / in);
		}

		/** Each foot's share of it: one after the other, and the first once more if it's far. {@code swings}: the foot the move then swings up (-1 for none) comes last, and goes on into that. */
		private void feet(float[] all, int n, int swings) {
			for (int way = 0; way < 2; way++) {
				float start = way == 0 ? this.from : this.leaves, length = (way == 0 ? this.there : this.back) - start, far = way == 0 ? this.far : -this.far;
				int steps = Mth.abs(far) > LONG ? 3 : 2;
				int leads = way == 1 || swings < 0 ? 0 : steps == 3 ? swings : 1 - swings;
				for (int i = 0; i < steps; i++) {
					int foot = (i + leads) % 2;
					float step = foot == leads && steps == 3 ? far * 0.5F : far, share = length / steps, middle = start + share * (i + 0.5F);
					float off = Math.max(start, middle - share * OVERLAPS * 0.5F), down = Math.min(start + length, middle + share * OVERLAPS * 0.5F), early = (down - off) * EARLY;
					ease(all, foot == 0 ? KneelLegs.RIGHT : KneelLegs.LEFT, Math.max(off + early, Math.min(ROOTED, down - early - STEP)), down - early, step);
					for (int k = 0; k < n; k++) {
						float p = Mth.clamp(((float) k / FINE - off) / (down - off), 0.0F, 1.0F);
						int lift = k * WIDE + KneelLegs.STANCE + foot;
						all[lift] = Math.max(all[lift], Math.min(STRIDE_LIFT, LIFT * Mth.abs(step)) * (float) Math.pow(Math.max(0.0F, Mth.sin(Mth.PI * p)), 1.4));
					}
				}
			}
			for (int k = 0; k < n; k++) {
				float t = (float) k / FINE, ahead = ahead(t);
				all[k * WIDE] = Math.min(all[k * WIDE], STAND - DIPS * Math.max(dips(t, this.from, this.there), dips(t, this.leaves, this.back)));
				all[k * WIDE + KneelLegs.RIGHT] -= ahead;
				all[k * WIDE + KneelLegs.LEFT] -= ahead;
			}
		}
	}

	/** How far ahead of where it began the body has walked at tick {@code t} (model pixels). */
	public float ahead(float t) {
		return this.strides == null ? 0.0F : this.strides.ahead(t);
	}

	/**
	 * How a body stands all through a move: {@link KneelLegs#stance} at every key and how far each foot is lifted, {@link #FINE} moments a tick.
	 * The keys of a blow may be a tick apart, and no legs are that quick: they set out before it, each foot in one step
	 * at a time, and a foot stays where it is for a key that has it nearly there.
	 */
	private static float[] walk(float[] times, float[][] stances, float[] lunges, @Nullable Strides strides) {
		int n = (Mth.ceil(times[times.length - 1] + STEPS) + 1) * FINE + 1;
		float[] all = new float[n * WIDE];
		// (one that was broken off goes on standing as it did, its feet wherever they were, till its second key)
		boolean left = times.length > 1 && stances[0] == stances[1];
		float[] at = left ? stances[0].clone() : new float[] {STAND, 0.0F, 0.0F, 0.0F, 0.0F};
		for (int i = 0; i < n; i++) {
			System.arraycopy(at, 0, all, i * WIDE, KneelLegs.STANCE);
		}
		float[] free = new float[2];
		int swings = -1;
		// (a move that starts in the middle of a crouch gets there by its next key)
		int first = left ? 2 : times.length > 1 && stances[0][KneelLegs.HIP] < STAND - STEP && times[1] < STEPS ? 1 : 0;
		// (and the last step is back to standing, past a key that's halfway to it)
		int past = times.length > 2 && times[times.length - 1] - times[times.length - 2] < STEPS ? times.length - 2 : -1;
		for (int i = first; i < times.length; i++) {
			if (i == past) {
				continue;
			}
			float[] to = stances[i];
			// (a leap is off the ground with both feet, and keeps its time)
			boolean leaps = to[KneelLegs.HIP] > STAND + STEP || at[KneelLegs.HIP] > STAND + STEP;
			float hip = leaps ? to[KneelLegs.HIP] : Math.min(to[KneelLegs.HIP], STAND);
			float[] ahead = {to[KneelLegs.RIGHT] + lunges[i], to[KneelLegs.LEFT] + lunges[i]};
			boolean last = i > 0 && i == times.length - 1;
			// (it stands again a little before the move is over)
			float end = last ? times[i] - RESTS : times[i], from = i == 0 ? end : i - 1 == past || last ? Math.min(times[i - 1], end - STEPS) : times[i - 1];
			if (last && i - 1 == past && Math.max(at[KneelLegs.RIGHT + 1], at[KneelLegs.LEFT + 1]) > LIFT_MOST) {
				from = Math.max(from, times[i - 2]); // (a foot stamped down on something has been there first)
			}
			float length = end - from, late = last ? 0.0F : LATE;
			boolean kneels = at[KneelLegs.HIP] < CROUCH && to[KneelLegs.HIP] < CROUCH;
			// (on the way down to a knee both go at once: the hips are soon too low to step under)
			boolean in = length >= IN_TURN && !(to[KneelLegs.HIP] < CROUCH && at[KneelLegs.HIP] > to[KneelLegs.HIP]) && Mth.abs(ahead[0] - at[KneelLegs.RIGHT]) >= STEP
				&& Mth.abs(ahead[1] - at[KneelLegs.LEFT]) >= STEP;
			if (hip != at[KneelLegs.HIP]) {
				float start = leaps ? from : Math.max(0.0F, Math.min(from, end + late - DROPS));
				ease(all, KneelLegs.HIP, start, leaps ? Math.max(end, start + STEP) : Math.max(end, start + DROPS), hip - at[KneelLegs.HIP]);
				at[KneelLegs.HIP] = hip;
			}
			for (int foot = 0; foot < 2; foot++) {
				int leg = foot == 0 ? KneelLegs.RIGHT : KneelLegs.LEFT;
				// (a foot that an old key has a little off the ground is on it)
				float high = to[leg + 1] < STEP ? 0.0F : to[leg + 1], far = ahead[foot] - at[leg], up = high - at[leg + 1];
				if (Mth.abs(far) < (kneels ? KNEELS : STEP)) {
					far = 0.0F;
				}
				if (far == 0.0F && up == 0.0F) {
					continue;
				}
				// (the second foot comes down just before the key, the first halfway to it)
				float down = in && foot == 0 ? end - length * 0.5F : end, off = in && foot == 1 ? from + length * 0.5F : from;
				// (a foot swung up, or stamped down, is the blow itself: it keeps its time)
				boolean blow = leaps || Mth.abs(up) > LIFT_MOST;
				float start = blow ? from : Math.max(free[foot], Math.min(off, down + late - STEPS));
				float done = blow || last ? Math.max(end, start + 1.0F) : Math.max(down, start + STEPS);
				free[foot] = done;
				float early = blow ? 0.0F : (done - start) * EARLY;
				ease(all, leg, blow ? start : Math.max(start + early, Math.min(ROOTED, done - early - STEP)), done - early, far);
				ease(all, leg + 1, start, done, up);
				for (int k = 0; k < n; k++) {
					float p = Mth.clamp(((float) k / FINE - start) / (done - start), 0.0F, 1.0F);
					all[k * WIDE + KneelLegs.STANCE + foot] += blow && !(last && up < 0.0F && at[leg] > 0.0F) ? 0.0F : Math.min(LIFT_MOST, LIFT * Mth.abs(far)) * Mth.square(Mth.sin(Mth.PI * p));
				}
				if (swings < 0 && !leaps && up > LIFT_MOST) {
					swings = foot;
				}
				// (one that has its knee up before or after goes there by itself)
				if (blow && !leaps && straight(ahead[foot], high) && straight(at[leg], at[leg + 1])) {
					// (swung up or stamped down with the leg nearly as straight as it ends, and not by way of a folded knee)
					for (int k = Mth.ceil(start * FINE); k < n && k < done * FINE; k++) {
						float out = Math.min(Mth.abs(all[k * WIDE + leg]), REACH), least = STAND - Mth.sqrt(REACH * REACH - out * out);
						all[k * WIDE + leg + 1] = Math.min(all[k * WIDE + leg + 1], least);
					}
				}
				at[leg] += far;
				at[leg + 1] = high;
			}
		}
		// (the body goes ahead over its feet)
		for (int k = 0, i = 0; k < n; k++) {
			float t = (float) k / FINE;
			while (i < times.length - 2 && t >= times[i + 1]) {
				i++;
			}
			float lunge = times.length < 2 ? 0.0F : Mth.lerp(PoseBlend.smooth((t - times[i]) / Math.max(0.001F, times[i + 1] - times[i])), lunges[i], lunges[i + 1]);
			all[k * WIDE + KneelLegs.RIGHT] -= lunge;
			all[k * WIDE + KneelLegs.LEFT] -= lunge;
		}
		if (strides != null) {
			strides.feet(all, n, swings);
		}
		// (a planted foot keeps its place: the hips come down to it, and not all at once: a straight leg folds far for a hair's breadth, so it's by the fold)
		float[] least = new float[n], folds = new float[n];
		// (a move may begin in a crouch, or end in one)
		float starts = left || all[0] < STAND - STEP ? -1.0F : 0.0F, ends = stances[times.length - 1][KneelLegs.HIP] < STAND - STEP ? 2.0F * n : times[times.length - 1] * FINE;
		for (int k = 0; k < n; k++) {
			least[k] = fold(Math.min(all[k * WIDE], Math.max(Math.min(reach(all, k, 0), reach(all, k, 1)), CROUCH - STEP)));
		}
		soften(least, folds, NEAR, NEAR, 0.5F, starts, ends);
		for (int k = 0; k < n; k++) {
			// (off the ground there's no fold)
			all[k * WIDE] = all[k * WIDE] > STAND ? all[k * WIDE] : REACH * Mth.cos(folds[k]);
		}
		// (and a foot goes up and comes down no quicker than its knee can: a little sooner, and not so high at first)
		float[] leg = new float[2];
		for (int foot = 0; foot < 2; foot++) {
			for (int k = 0; k < n; k++) {
				least[k] = knee(all, k, foot, all[k * WIDE + KneelLegs.STANCE + foot], leg);
			}
			soften(least, folds, NEAR, ROUND, 1.0F, starts, ends);
			for (int k = 0; k < n; k++) {
				if (Mth.abs(folds[k] - least[k]) < SAME) {
					continue;
				}
				// (up to the height of the hip: over that the leg stretches again)
				float low = 0.0F, high = knee(all, k, foot, 0.0F, leg) >= folds[k] ? 0.0F
					: Mth.clamp(all[k * WIDE] - all[k * WIDE + (foot == 0 ? KneelLegs.RIGHT : KneelLegs.LEFT) + 1], 0.0F, LIFT_MOST + STEP);
				for (int i = 0; i < 9 && high > 0.0F; i++) {
					float middle = (low + high) * 0.5F;
					if (knee(all, k, foot, middle, leg) < folds[k]) {
						low = middle;
					} else {
						high = middle;
					}
				}
				all[k * WIDE + KneelLegs.STANCE + foot] = high;
			}
		}
		return all;
	}

	/**
	 * {@code from} into {@code to}: the most within {@code most} moments on either side, then the middle of {@code wide} on either side, and no
	 * more than {@code share} of what a knee folds from standing since the start (unless {@code starts} is below 0) and till {@code ends}.
	 */
	private static void soften(float[] from, float[] to, int most, int wide, float share, float starts, float ends) {
		int n = from.length;
		float[] near = new float[n];
		for (int k = 0; k < n; k++) {
			for (int j = Math.max(0, k - most); j <= Math.min(n - 1, k + most); j++) {
				near[k] = Math.max(near[k], from[j]);
			}
		}
		for (int k = 0; k < n; k++) {
			float sum = 0.0F;
			for (int j = k - wide; j <= k + wide; j++) {
				sum += j < 0 ? 0.0F : near[Math.min(j, n - 1)];
			}
			to[k] = Math.min(sum / (2 * wide + 1), share * Math.min(starts < 0.0F ? MOST_FOLD : quick(k), quick(ends - k)));
		}
	}

	/** How far a knee folds from standing in {@code k} moments (radians). */
	private static float quick(float k) {
		return k <= 0.0F ? 0.0F : k < GATHERS ? QUICK * k * k : QUICK * GATHERS * (2.0F * k - GATHERS);
	}

	/** How far a thigh folds (radians) under hips at {@code hip} with its foot under them. */
	private static float fold(float hip) {
		return (float) Math.acos(Mth.clamp(hip / REACH, 0.0F, 1.0F));
	}

	/** How far the knee is bent at moment {@code k} of {@link #walk} with its foot {@code lifted} so high. */
	private static float knee(float[] all, int k, int foot, float lifted, float[] leg) {
		int ankle = k * WIDE + (foot == 0 ? KneelLegs.RIGHT : KneelLegs.LEFT);
		KneelLegs.solve(all[k * WIDE], all[ankle], all[ankle + 1], lifted, leg, 0);
		return leg[1];
	}

	/** Whether the leg of a standing body that has its foot {@code ahead} and {@code high} is nearly straight. */
	private static boolean straight(float ahead, float high) {
		return ahead * ahead + (STAND - high) * (STAND - high) >= (REACH - STEP) * (REACH - STEP);
	}

	/** How high the hips may be at most at moment {@code k} of {@link #walk} for a foot to be where it is. */
	private static float reach(float[] all, int k, int foot) {
		int leg = k * WIDE + (foot == 0 ? KneelLegs.RIGHT : KneelLegs.LEFT);
		float far = Math.min(Mth.abs(all[leg]), REACH);
		return all[leg + 1] + all[k * WIDE + KneelLegs.STANCE + foot] + Mth.sqrt(REACH * REACH - far * far);
	}

	/** {@code far} more of {@code what} in {@link #walk} from {@code end} on, eased in from {@code start}. */
	private static void ease(float[] all, int what, float start, float end, float far) {
		for (int k = 0; k * WIDE < all.length; k++) {
			all[k * WIDE + what] += far * PoseBlend.smooth(((float) k / FINE - start) / (end - start));
		}
	}

	private float at(float t, int what) {
		int last = this.all.length / WIDE - 1;
		float at = Mth.clamp(t * FINE, 0.0F, last);
		int i = Math.min((int) at, last - 1);
		return Mth.lerp(at - i, this.all[i * WIDE + what], this.all[(i + 1) * WIDE + what]);
	}

	/** How the body stands at tick {@code t}, as {@link KneelLegs#stance} has it: a move broken off there goes on from it. */
	public float[] stance(float t) {
		float[] at = new float[KneelLegs.STANCE];
		for (int i = 0; i < at.length; i++) {
			at[i] = at(t, i);
		}
		for (int foot = 0; foot < 2; foot++) {
			float lifted = at(t, KneelLegs.STANCE + foot);
			if (lifted > 0.0F) {
				// (lifted from where the sole of its leaning shin stood on its edge)
				int high = (foot == 0 ? KneelLegs.RIGHT : KneelLegs.LEFT) + 1;
				KneelLegs.solve(at[KneelLegs.HIP], at[high - 1], at[high], lifted, LEG, 0);
				at[high] = Math.max(at[high], KneelLegs.edge(LEG[0] + LEG[1])) + lifted;
			}
		}
		return at;
	}

	/**
	 * Where both legs are in the eyes of the body over them, bent and turned as {@link #leg} has it: of the right and then the left the hip's place,
	 * the thigh's turn (x, y, z, w) and the knee's fold, {@link #LEGS} numbers from {@code from} on. For any thread.
	 */
	public void legs(float t, float pitch, float twist, float splay, float pivot, float[] into, int from) {
		float[] leg = new float[2];
		Quaternionf tilt = new Quaternionf().rotationX(-pitch * Mth.DEG_TO_RAD).rotateY(twist * Mth.DEG_TO_RAD), turn = new Quaternionf();
		Vector3f at = new Vector3f();
		for (int foot = 0; foot < 2; foot++) {
			int ankle = foot == 0 ? KneelLegs.RIGHT : KneelLegs.LEFT, i = from + foot * LEGS / 2;
			KneelLegs.solve(hip(t), at(t, ankle), at(t, ankle + 1), at(t, KneelLegs.STANCE + foot), leg, 0);
			tilt.transform(at.set(foot == 0 ? -ASIDE : ASIDE, STAND - pivot, 0.0F));
			turn.rotationY(foot == 0 ? splay : -splay).rotateX(leg[0]).premul(tilt);
			into[i] = at.x;
			into[i + 1] = at.y + pivot;
			into[i + 2] = at.z;
			into[i + 3] = turn.x;
			into[i + 4] = turn.y;
			into[i + 5] = turn.z;
			into[i + 6] = turn.w;
			into[i + 7] = leg[1];
		}
	}

	/** How high the hips are at tick {@code t} (model pixels, {@link KneelLegs#sunk}). */
	public float hip(float t) {
		return at(t, KneelLegs.HIP);
	}

	/**
	 * Lays the keys' right ({@code foot} 0) or left leg at tick {@code t}: its foot is where the move has it on the ground, whichever way the body
	 * over it is bent ({@code pitch}) and turned ({@code twist}, degrees) about {@code pivot} (the model's own height of it), {@code w} of the way in
	 * (and no more than {@code most} of the leg itself). How far its knee bends.
	 */
	public float leg(ModelPart leg, int foot, float t, float w, float pitch, float twist, float splay, float pivot, float most) {
		int ankle = foot == 0 ? KneelLegs.RIGHT : KneelLegs.LEFT;
		float settled = Mth.clamp(t / SETTLES, 0.0F, most);
		KneelLegs.solve(hip(t), at(t, ankle), at(t, ankle + 1), at(t, KneelLegs.STANCE + foot), LEG, 0);
		TILT.rotationX(-pitch * Mth.DEG_TO_RAD * w).rotateY(twist * Mth.DEG_TO_RAD * w);
		WAS.rotationZYX(leg.zRot, leg.yRot, leg.xRot);
		TURN.rotationY(splay).rotateX(LEG[0]);
		WAS.slerp(TURN, settled).premul(TILT).getEulerAnglesZYX(AT);
		leg.xRot = AT.x;
		leg.yRot = AT.y;
		leg.zRot = AT.z;
		TILT.transform(AT.set(leg.x, leg.y - pivot, leg.z));
		leg.x = AT.x;
		leg.y = AT.y + pivot;
		leg.z = AT.z;
		return LEG[1] * settled;
	}
}
