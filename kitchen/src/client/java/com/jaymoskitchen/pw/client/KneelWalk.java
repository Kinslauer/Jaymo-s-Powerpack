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
	private static final float DIPS = 1.0F, DIPS_IN = 3.0F, STRIDE_LIFT = 1.5F;
	/** Hips lower than this are a kneel, or as low as one. */
	private static final float CROUCH = 9.0F;
	/** From so many ticks between two keys the feet step one after the other; a step takes this long and a drop of the hips this long at least. */
	private static final float IN_TURN = 5.0F, STEPS = 7.0F, DROPS = 5.0F;
	/** They're done this long after the key they belong to, if there's too little time before it (ticks). */
	private static final float LATE = 0.5F, RESTS = 0.5F;
	/** The legs are the move's own after this (ticks): it sets out from standing, and knees bent before the thighs follow would jump. */
	private static final float SETTLES = 1.25F;
	/** How far a leg reaches from its hip to its ankle (model pixels). */
	private static final float REACH = 12.0F;
	/** So many moments of {@link #all} are a tick, this many on each side soften the hips, and so many numbers a moment. */
	private static final int FINE = 2, SOFT = 1, WIDE = KneelLegs.STANCE + 2;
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

		/** Each foot's share of it: one after the other, and the first once more if it's far. */
		private void feet(float[] all, int n) {
			for (int way = 0; way < 2; way++) {
				float start = way == 0 ? this.from : this.leaves, length = (way == 0 ? this.there : this.back) - start, far = way == 0 ? this.far : -this.far;
				int steps = Mth.abs(far) > LONG ? 3 : 2;
				for (int i = 0; i < steps; i++) {
					int foot = i % 2;
					float step = foot == 0 && steps == 3 ? far * 0.5F : far, off = start + length * i / steps, down = start + length * (i + 1) / steps;
					ease(all, foot == 0 ? KneelLegs.RIGHT : KneelLegs.LEFT, off, down, step);
					for (int k = 0; k < n; k++) {
						float p = Mth.clamp(((float) k / FINE - off) / (down - off), 0.0F, 1.0F);
						int lift = k * WIDE + KneelLegs.STANCE + foot;
						all[lift] = Math.max(all[lift], Math.min(STRIDE_LIFT, LIFT * Mth.abs(step)) * Mth.square(Mth.sin(Mth.PI * p)));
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
		for (int i = 0; i < n; i++) {
			all[i * WIDE] = STAND;
		}
		float[] at = {STAND, 0.0F, 0.0F, 0.0F, 0.0F}, free = new float[2];
		// (a move that starts in the middle of a crouch gets there by its next key)
		int first = times.length > 1 && stances[0][KneelLegs.HIP] < STAND - STEP && times[1] < STEPS ? 1 : 0;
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
				ease(all, leg, start, done, far);
				ease(all, leg + 1, start, done, up);
				for (int k = 0; k < n; k++) {
					float p = Mth.clamp(((float) k / FINE - start) / (done - start), 0.0F, 1.0F);
					all[k * WIDE + KneelLegs.STANCE + foot] += blow ? 0.0F : Math.min(LIFT_MOST, LIFT * Mth.abs(far)) * Mth.square(Mth.sin(Mth.PI * p));
				}
				if (blow && !leaps) {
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
			strides.feet(all, n);
		}
		// (a planted foot keeps its place: the hips come down to it, and not all at once)
		float[] least = new float[n], hips = new float[n];
		for (int k = 0; k < n; k++) {
			least[k] = Math.min(all[k * WIDE], Math.max(Math.min(reach(all, k, 0), reach(all, k, 1)), CROUCH - STEP));
		}
		for (int k = 0; k < n; k++) {
			hips[k] = least[k];
			for (int j = Math.max(0, k - SOFT); j <= Math.min(n - 1, k + SOFT); j++) {
				hips[k] = Math.min(hips[k], least[j]);
			}
		}
		for (int k = 0; k < n; k++) {
			float sum = 0.0F;
			for (int j = k - SOFT; j <= k + SOFT; j++) {
				sum += j < 0 ? STAND : hips[Math.min(j, n - 1)];
			}
			all[k * WIDE] = sum / (2 * SOFT + 1);
		}
		return all;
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
