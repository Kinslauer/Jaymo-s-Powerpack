package com.jaymospowers.client.fight;

import com.jaymospowers.fight.anim.BodyRig;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The arms of one frame, kept out of the chest and the head ({@link ArmClear}, {@link TwoHands}) in the pose they're in ({@link #solve}) and
 * on the way there from the one before ({@link #follow}, {@link PoseEase}); and a weapon that a fight's pose draws off its {@link BodyRig}
 * taken along, so it stays in the fists. The sums of {@link PoseGuard}.
 */
final class HeldArms {
	/** The arms among {@link PoseEase}'s parts. */
	static final int RIGHT = 2, LEFT = 3;

	// (the render thread's own, used over and over)
	private static final ArmClear CLEAR = new ArmClear();
	private static final ArmClear.Limb ONE = new ArmClear.Limb(), OTHER = new ArmClear.Limb();
	private static final TwoHands HANDS = new TwoHands();

	/** One body: its two-handed hold, and how far each elbow is folded for it (the right and the left, radians). */
	static final class Track {
		final TwoHands.Track hands = new TwoHands.Track();
		final float[] fold = new float[2];
		/** The two-handed hold as it was before this frame. */
		private final TwoHands.Track before = new TwoHands.Track();
		private final Blade blade = new Blade(), second = new Blade();
		/** In which hand a fight's weapon was drawn last, and where the other hand was on it (its frame, pixels from the grip). */
		private int main;
		private final Vector3f other = new Vector3f();
	}

	/** A weapon drawn off the rig: how it was last, and how far that was from the pose after. */
	private static final class Blade {
		final Vector3f at = new Vector3f(), atOff = new Vector3f();
		final Quaternionf turn = new Quaternionf(), turnOff = new Quaternionf();
		private float seen = Float.NaN;
		/** Whether it was drawn so before the change of pose going on. */
		boolean eased;

		void changed(Vector3f grip, Quaternionf blade, boolean same, float age) {
			this.eased = same && Math.abs(age - this.seen) <= LOST;
			this.at.sub(grip, this.atOff);
			this.turnOff.set(blade).conjugate().premul(this.turn);
		}

		void drawn(Vector3f grip, Quaternionf blade, float age) {
			this.at.set(grip);
			this.turn.set(blade);
			this.seen = age;
		}

		void ease(Quaternionf blade, float left) {
			blade.premul(new Quaternionf().slerp(this.turnOff, left)).normalize();
		}
	}

	/** Not drawn for this long (ticks), a weapon starts afresh. */
	private static final float LOST = 3.0F;

	private HeldArms() {
	}

	private static int main(SwingPose.Posed held) {
		return held.hand > 0 ? RIGHT : LEFT;
	}

	private static boolean both(SwingPose.Posed held) {
		return held.hold.both() && !held.offFree && held.shieldSide == 0 && held.wardSide == 0;
	}

	/**
	 * The arms of a pose as they're to be drawn once it has the body: {@code now} is laid so that neither is in the chest or the head,
	 * and both hands of a long weapon are on it ({@link TwoHands}). {@code held}: the fight's pose if its weapon is drawn off the rig,
	 * which then goes along with the fist; {@code fight}: that pose either way; {@code folds}: whether the elbows may fold for it.
	 */
	static void solve(Track track, PoseEase.Parts now, SwingPose.@Nullable Posed held, SwingPose.@Nullable Posed fight, boolean folds, float age, float[] chest, float[] head,
		float[] right, float[] left) {
		body(now, chest, head);
		limbs(now, fight, track, right, left);
		track.before.set(track.hands);
		if (folds && held != null && both(held)) {
			onto(track, now, held, age, 0.0F, null);
		} else {
			clear(now, held, fight);
		}
	}

	/** Both arms on the weapon where the rig has it by now. */
	private static void onto(Track track, PoseEase.Parts now, SwingPose.Posed held, float age, float left, @Nullable Vector3f from) {
		ArmClear.Limb mine = main(held) == RIGHT ? ONE : OTHER, others = main(held) == RIGHT ? OTHER : ONE;
		Vector3f way = ahead(now);
		held.rig.grip.fma(HANDS.lay(track.hands, age, CLEAR, mine, others, held.rig.grip, held.rig.blade, way, now.turn[1], held.hold,
			held.pose[com.jaymospowers.fight.anim.BodyClips.BRACE], left, from), way);
		track.fold[0] = ONE.bend;
		track.fold[1] = OTHER.bend;
		take(now);
	}

	/**
	 * While a change of pose is going on, with a weapon the rig drew in the pose before as well: it goes from there to where the new pose has
	 * it by itself, and not with the wrist, which may lie along it otherwise in the one pose than in the other. True if both arms have been
	 * laid on it, as {@link #solve} lays them, and there's nothing more to do. {@code changed}: the pose changed this frame.
	 */
	static boolean carry(Track track, PoseEase.Parts now, SwingPose.@Nullable Posed held, SwingPose.@Nullable Posed fight, float left, boolean changed,
		boolean folds, float age, float[] chest, float[] head, float[] right, float[] leftArm) {
		if (held == null) {
			track.blade.eased = track.second.eased = false;
			return false;
		}
		BodyRig rig = held.rig;
		if (changed) {
			track.blade.changed(rig.grip, rig.blade, track.main == main(held), age);
			track.second.changed(rig.offGrip, rig.offBlade, track.main == main(held), age);
		}
		if (!track.blade.eased || !folds || !both(held)) {
			return false;
		}
		rig.grip.fma(left, track.blade.atOff);
		track.blade.ease(rig.blade, left);
		track.hands.set(track.before);
		body(now, chest, head);
		limbs(now, fight, track, right, leftArm);
		onto(track, now, held, age, left, changed ? track.other : null);
		return true;
	}

	/** Once the arms and the weapon are as they'll be drawn; {@code bends}: how far each elbow is folded. */
	static void drawn(Track track, PoseEase.Parts now, SwingPose.@Nullable Posed held, float age, float[] bends, float[] right, float[] left) {
		if (held == null || age == track.blade.seen) {
			return;
		}
		int main = main(held), other = RIGHT + LEFT - main;
		track.main = main;
		track.blade.drawn(held.rig.grip, held.rig.blade, age);
		if (held.rig.second != null) {
			track.second.drawn(held.rig.offGrip, held.rig.offBlade, age);
		}
		track.other.set(new Hand(now, other, other == RIGHT ? right : left, bends[other - RIGHT]).at).sub(held.rig.grip).rotate(new Quaternionf(held.rig.blade).conjugate());
	}

	/**
	 * While a change of pose is going on ({@code left} of it still to go): {@code now} is {@code solved} eased. The weapon goes along with
	 * the fist that holds it, the other hand back to its place on it as the change runs out, and what the change takes through the body
	 * is brought out of it. {@code bends}: how far each elbow is folded by now.
	 */
	static void follow(Track track, PoseEase.Parts solved, PoseEase.Parts now, SwingPose.@Nullable Posed held, SwingPose.@Nullable Posed fight, float left, float[] bends,
		boolean clear, float[] chest, float[] head, float[] right, float[] leftArm) {
		boolean both = held != null && both(held);
		limbs(now, fight, track, right, leftArm);
		if (held != null) {
			int main = main(held), other = RIGHT + LEFT - main;
			boolean fists = fight.hold == BodyRig.Grip.FISTS;
			Hand was = new Hand(solved, main, main == RIGHT ? right : leftArm, fists ? 0.0F : track.fold[main - RIGHT]),
				is = new Hand(now, main, main == RIGHT ? right : leftArm, bends[main - RIGHT]);
			if (both) {
				Hand place = new Hand(solved, other, other == RIGHT ? right : leftArm, track.fold[other - RIGHT]);
				Hand hand = new Hand(now, other, other == RIGHT ? right : leftArm, bends[other - RIGHT]);
				was.taken(is, place.at);
				Vector3f from = new Vector3f(hand.at).sub(now.at[other]), to = place.at.sub(now.at[other]);
				if (to.lengthSquared() > 1.0F && from.lengthSquared() > 1.0F) {
					now.turn[other].premul(new Quaternionf().slerp(new Quaternionf().rotationTo(from, to), 1.0F - left)).normalize();
				}
				// (and the shoulder after it, for what the arm is short or long, but not into the chest)
				Vector3f miss = place.at.add(now.at[other]).sub(new Hand(now, other, other == RIGHT ? right : leftArm, bends[other - RIGHT]).at).mul(1.0F - left);
				Vector3f inward = now.turn[1].transform(new Vector3f(other == RIGHT ? 1.0F : -1.0F, 0.0F, 0.0F));
				miss.fma(-Math.max(0.0F, miss.dot(inward)), inward);
				float far = miss.length();
				now.at[other].fma(far > ArmClear.SHOULDER ? ArmClear.SHOULDER / far : 1.0F, miss);
			}
			was.taken(is, held.rig.grip);
			if (track.blade.eased) {
				track.blade.ease(held.rig.blade, left);
			} else {
				held.rig.blade.premul(was.round(is));
			}
			if (held.rig.second != null) {
				Hand off = new Hand(solved, other, other == RIGHT ? right : leftArm, 0.0F), on = new Hand(now, other, other == RIGHT ? right : leftArm, bends[other - RIGHT]);
				off.taken(on, held.rig.offGrip);
				if (track.second.eased) {
					track.second.ease(held.rig.offBlade, left);
				} else {
					held.rig.offBlade.premul(off.round(on));
				}
			}
		}
		if (!clear) {
			return;
		}
		body(now, chest, head);
		limbs(now, fight, track, right, leftArm);
		ONE.bend = bends[0];
		OTHER.bend = bends[1];
		if (both) {
			Vector3f way = ahead(now);
			held.rig.grip.fma(CLEAR.ahead(ONE, OTHER, way, ArmClear.SHOULDER), way);
			take(now);
		} else {
			clear(now, held, fight);
		}
	}

	/** Each arm for itself out of the chest and the head, a weapon in its hand with it. */
	private static void clear(PoseEase.Parts now, SwingPose.@Nullable Posed held, SwingPose.@Nullable Posed fight) {
		Vector3f way = ahead(now);
		if (fight != null && fight.hold == BodyRig.Grip.FISTS) {
			// (bent arms, as quick as a punch: swung out, they'd come out now this way, now that)
			CLEAR.ahead(ONE, null, way, ArmClear.AHEAD);
			CLEAR.ahead(OTHER, null, way, ArmClear.AHEAD);
		} else if (held != null && both(held)) {
			held.rig.grip.fma(CLEAR.ahead(ONE, OTHER, way, ArmClear.AHEAD), way);
		} else if (held != null) {
			ArmClear.Limb mine = main(held) == RIGHT ? ONE : OTHER, others = main(held) == RIGHT ? OTHER : ONE;
			held.rig.grip.fma(CLEAR.ahead(mine, null, way, ArmClear.SHOULDER), way);
			if (held.rig.second != null) {
				held.rig.offGrip.fma(CLEAR.ahead(others, null, way, ArmClear.SHOULDER), way);
			} else {
				CLEAR.swing(others);
			}
		} else {
			CLEAR.swing(ONE);
			CLEAR.swing(OTHER);
		}
		take(now);
	}

	private static Vector3f ahead(PoseEase.Parts now) {
		return now.turn[1].transform(new Vector3f(0, 0, -1));
	}

	private static void body(PoseEase.Parts now, float[] chest, float[] head) {
		CLEAR.part(0, chest, now.at[1].x, now.at[1].y, now.at[1].z, now.turn[1]);
		CLEAR.part(1, head, now.at[0].x, now.at[0].y, now.at[0].z, now.turn[0]);
	}

	private static void limbs(PoseEase.Parts now, SwingPose.@Nullable Posed fight, Track track, float[] right, float[] left) {
		boolean fists = fight != null && fight.hold == BodyRig.Grip.FISTS;
		limb(ONE, now, RIGHT, right, fists ? fight.rig.rightArm.bend : 0.0F);
		limb(OTHER, now, LEFT, left, fists ? fight.rig.leftArm.bend : 0.0F);
	}

	private static void take(PoseEase.Parts now) {
		now.at[RIGHT].set(ONE.x, ONE.y, ONE.z);
		now.turn[RIGHT].set(ONE.turn);
		now.at[LEFT].set(OTHER.x, OTHER.y, OTHER.z);
		now.turn[LEFT].set(OTHER.turn);
	}

	/** Where a fist is at the end of an arm folded at the elbow, and how it's turned. */
	static final class Hand {
		final Vector3f at = new Vector3f();
		final Quaternionf turn = new Quaternionf();

		Hand(PoseEase.Parts parts, int arm, float[] box, float bend) {
			this.turn.set(parts.turn[arm]).rotateX(-bend);
			parts.turn[arm].transform(this.at.set((box[0] + box[3]) * 0.5F, BodyRig.ELBOW, 0.0F)).add(parts.at[arm]);
			this.at.add(this.turn.transform(new Vector3f(0.0F, BodyRig.FIST - BodyRig.ELBOW, 0.0F)));
		}

		/** What turns this hand into {@code to}. */
		Quaternionf round(Hand to) {
			return new Quaternionf(this.turn).conjugate().premul(to.turn);
		}

		/** {@code point} taken along from this hand to where it has gone. */
		void taken(Hand to, Vector3f point) {
			point.sub(this.at).rotate(round(to)).add(to.at);
		}
	}

	private static void limb(ArmClear.Limb limb, PoseEase.Parts now, int part, float[] box, float bend) {
		limb.set(box, part == RIGHT ? -1 : 1, now.at[part].x, now.at[part].y, now.at[part].z, now.turn[part], bend);
	}
}
