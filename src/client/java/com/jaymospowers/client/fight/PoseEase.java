package com.jaymospowers.client.fight;

import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * No body jumps from one pose into another. Each pose moves smoothly by itself, but where one leaves the body and the next
 * takes it, head and limbs were somewhere else from one frame to the next. Whenever that happens, how far the new pose is from
 * the last one drawn is kept, and let go over {@link #TICKS}: the new pose runs at its own pace from the start, and the
 * difference fades away over it, and what was turning turns on a little first: stopped short, it would halt and set off again. While one pose has the body nothing is changed, so no blow is softened. Only the sums are
 * here; whose pose it is, {@link PoseGuard} says.
 */
final class PoseEase {
	/** How long a change of pose takes (ticks). */
	static final float TICKS = 4.0F;
	/** Not seen for this long (ticks), a body starts afresh. */
	static final float LOST = 3.0F;
	/** How much of its last step a part turns on by as the pose changes. */
	static final float ON = 0.75F;
	/** The head, body, right and left arm, right and left leg; of which the limbs bend. */
	static final int PARTS = 6, LIMBS = 4;
	/** So many of them are over the hips. */
	private static final int UPPER = 4;

	/** Where a body's parts are and how they're turned. */
	static final class Parts {
		final Vector3f[] at = new Vector3f[PARTS];
		final Quaternionf[] turn = new Quaternionf[PARTS];

		Parts() {
			for (int i = 0; i < PARTS; i++) {
				this.at[i] = new Vector3f();
				this.turn[i] = new Quaternionf();
			}
		}

		void set(Parts from) {
			for (int i = 0; i < PARTS; i++) {
				this.at[i].set(from.at[i]);
				this.turn[i].set(from.turn[i]);
			}
		}
	}

	/** One body: whose pose it had, how it was drawn last, and how far that was from the pose after. */
	static final class Track {
		private long owner;
		private float seen = Float.NaN, since, took;
		private boolean easing;
		private final Parts drawn = new Parts(), off = new Parts();
		/** How far each part turned in the last step it was drawn with, which took {@link #took} (ticks). */
		private final Quaternionf[] step = new Quaternionf[PARTS];
		/** The elbows and knees the same way: the angle, the joint and 1 for a sideways one (as {@code KneeBend} has them). */
		private final float[][] bent = new float[LIMBS][3], bendOff = new float[LIMBS][3];
		/** So many of its parts ease, and of its limbs: the hands or feet of a pose that has come may be at one spot. */
		private int parts, limbs;
		/** The pose has changed, and how far these of its elbows and knees are off isn't known yet: a bit for each. */
		private int bends;
		/** The pose has changed this frame. */
		boolean changed;

		Track() {
			for (int i = 0; i < PARTS; i++) {
				this.step[i] = new Quaternionf();
			}
		}
	}

	private static final Quaternionf EASED = new Quaternionf();

	private PoseEase() {
	}

	/**
	 * One frame of a body at {@code now} (ticks), posed as {@code parts}, which is moved to where it's to be drawn; the share
	 * of the last change that's still to go (0 for none). {@code pinned}: the hands or feet are at one spot, and go there at once, the
	 * body with them; {@code head}: the head is free even so; {@code arms}: only the
	 * feet are at one spot.
	 */
	static float step(Track track, Parts parts, long owner, boolean pinned, boolean head, boolean arms, float now) {
		float passed = now - track.seen;
		track.changed = false;
		if (!(Math.abs(passed) <= LOST)) {
			track.easing = false;
			track.bends = 0;
			track.owner = owner;
			for (int i = 0; i < LIMBS; i++) {
				track.bent[i][0] = track.bendOff[i][0] = 0.0F;
			}
		} else if (passed == 0.0F && owner != track.owner) {
			return 0.0F; // (the same body shown a second time in a frame, in another state)
		}
		if (owner != track.owner) {
			track.owner = owner;
			track.changed = true;
			track.parts = arms ? UPPER : !pinned ? PARTS : head ? 1 : 0;
			track.limbs = arms ? 2 : pinned ? 0 : LIMBS;
			track.easing = track.parts > 0;
			track.bends = (1 << track.limbs) - 1;
			track.since = now;
			for (int i = track.limbs; i < LIMBS; i++) {
				track.bendOff[i][0] = 0.0F;
			}
			for (int i = 0; i < track.parts; i++) {
				track.drawn.at[i].sub(parts.at[i], track.off.at[i]);
				track.off.turn[i].set(parts.turn[i]).conjugate().premul(track.drawn.turn[i]);
				on(track.off.turn[i], track.step[i], passed, track.took);
			}
		}
		float left = 0.0F;
		if (track.easing) {
			left = left(now - track.since);
			track.easing = left > 0.0F;
			for (int i = 0; i < track.parts && left > 0.0F; i++) {
				parts.at[i].fma(left, track.off.at[i]);
				parts.turn[i].premul(EASED.identity().slerp(track.off.turn[i], left));
			}
		}
		return left;
	}

	/** {@code turn}, turned on as far as {@link #ON} says by now: {@code passed} ticks after a {@code step} that took {@code took}, or 0 if that isn't known. */
	static void on(Quaternionf turn, Quaternionf step, float passed, float took) {
		if (took > 0.0F && passed > 0.0F) {
			turn.premul(EASED.identity().slerp(step, ON * Math.min(1.0F, passed / took))).normalize();
		}
	}

	/** Whether the change that is going on still will be at {@code now}, with no new one: {@link #step} then eases every part. */
	static boolean goesOn(Track track, long owner, float now) {
		float passed = now - track.seen;
		return track.easing && track.parts == PARTS && owner == track.owner && Math.abs(passed) <= LOST && left(now - track.since) > 0.0F;
	}

	/** How much of a change {@code since} ticks ago is still to go. */
	static float left(float since) {
		float e = Mth.clamp(since / TICKS, 0.0F, 1.0F);
		return 1.0F - e * e * (3.0F - 2.0F * e);
	}

	/** Once {@code parts} is as it will be drawn. */
	static void drawn(Track track, Parts parts, float now) {
		if (now != track.seen) {
			float passed = now - track.seen;
			track.took = passed > 0.0F && passed <= LOST ? passed : 0.0F;
			for (int i = 0; i < PARTS; i++) {
				track.step[i].set(track.drawn.turn[i]).conjugate().premul(parts.turn[i]);
			}
			track.drawn.set(parts);
			track.seen = now;
		}
	}

	/** How far limb {@code i} is folded at this point of a change, before it's drawn: {@code now} is how far its pose folds it, {@code left} what's to go. */
	static float bent(Track track, int i, float now, float left) {
		return left <= 0.0F || i >= track.limbs ? now : now + left * ((track.bends & 1 << i) != 0 ? track.bent[i][0] - now : track.bendOff[i][0]);
	}

	/** {@code told}: the limbs this is for, a bit for each. {@code bends}: how each elbow and knee is folded (the angle, the joint and 1 if sideways); how much further it's to be is written there. {@code laid}: the elbows are as they're to be. */
	static void bend(Track track, int told, float[][] bends, float left, boolean laid) {
		for (int i = 0; i < LIMBS; i++) {
			if ((told & 1 << i) == 0) {
				continue;
			}
			float[] now = bends[i], was = track.bent[i], off = track.bendOff[i];
			if ((track.bends & 1 << i) != 0) {
				// (a joint can't ease from one way of folding into another)
				boolean alike = now[0] == 0.0F || was[0] == 0.0F || now[2] == was[2];
				float[] like = now[0] == 0.0F ? was : now;
				off[0] = alike ? was[0] - now[0] : 0.0F;
				off[1] = like[1];
				off[2] = like[2];
			}
			if (laid && i < 2) {
				off[0] = 0.0F;
			}
			boolean straight = now[0] == 0.0F;
			float more = left > 0.0F && (straight || now[2] == off[2]) ? off[0] * left : 0.0F;
			was[0] = now[0] + more;
			was[1] = now[1] = straight ? off[1] : now[1];
			was[2] = now[2] = straight ? off[2] : now[2];
			now[0] = more;
		}
		track.bends &= ~told;
	}
}
