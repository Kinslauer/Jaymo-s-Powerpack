package com.jaymospowers.client.fight;

import com.jaymospowers.fight.anim.BodyRig;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;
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
	static final TwoHands HANDS = new TwoHands();
	private static final Vector3f HIP = new Vector3f(), KNEE = new Vector3f(), POINT = new Vector3f(), AHEAD = new Vector3f(), FROM = new Vector3f(), INWARD = new Vector3f();
	private static final Quaternionf THIGHS = new Quaternionf(), SHINS = new Quaternionf(), ROUND = new Quaternionf(), EASED = new Quaternionf();
	private static final Hand SOLVED = new Hand(), DRAWN = new Hand(), PLACE = new Hand(), OTHERS = new Hand();
	private static final ShaftClear.Arms ON = new ShaftClear.Arms();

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
		/** The weapon kept out of the body and the floor, as it was before this frame, and the other hand's. */
		private final ShaftClear.Track shaft = new ShaftClear.Track(), shaftBefore = new ShaftClear.Track(), secondShaft = new ShaftClear.Track();
		/** Where the pose had a weapon that both arms are on, before it was brought out of anything. */
		private final Vector3f grip = new Vector3f();
		private final Quaternionf line = new Quaternionf();
		/** Both arms are laid on it in this frame's pose: only {@link #solve} does, so a pose it isn't asked for has to say no. */
		boolean laid;
		/** How far its feet on the ground had each leg off the pose, as it was drawn last: its turn, its hip and its knee. */
		private final Quaternionf[] stood = {new Quaternionf(), new Quaternionf()};
		private final Vector3f[] hip = {new Vector3f(), new Vector3f()};
		private final float[] knee = new float[2];
	}

	/** As a leg is drawn: {@code from} is how the pose had it. */
	static void stood(Track track, int i, Vector3f fromAt, Quaternionf from, Vector3f at, Quaternionf turn, float knee) {
		track.stood[i].set(from).conjugate().premul(turn);
		at.sub(fromAt, track.hip[i]);
		track.knee[i] = knee;
	}

	private static final ShaftClear SHAFT = new ShaftClear();
	/** What a weapon is kept out of: the chest, the head, and each leg's two halves. */
	private static final TurnedBox[] BODY = {new TurnedBox(), new TurnedBox(), new TurnedBox(), new TurnedBox(), new TurnedBox(), new TurnedBox()};
	private static final float[] THIGH = {-2, 1, -2, 2, BodyRig.KNEE, 2}, SHIN = {-2, BodyRig.KNEE, -2, 2, BodyRig.SOLE, 2};
	/** What its guard is kept out of: the chest, the head, and both arms. */
	private static final TurnedBox[] NEAR = new TurnedBox[6];
	private static ShaftClear.@Nullable Reach reach, secondReach;
	private static @Nullable Vector4f floor;
	private static boolean blow;

	/** For the frame that is next: how long its weapons are (null for one that is left as it is), where the floor is, and whether they strike ({@link ShaftClear#clear}). */
	static void about(ShaftClear.@Nullable Reach main, ShaftClear.@Nullable Reach second, @Nullable Vector4f ground, boolean striking) {
		reach = main;
		secondReach = second;
		floor = ground;
		blow = striking;
	}

	private static TurnedBox[] in(Track track, PoseEase.Parts now, BodyRig rig, float[] chest, float[] head) {
		BODY[0].set(chest, now.at[1].x, now.at[1].y, now.at[1].z, now.turn[1]);
		BODY[1].set(head, now.at[0].x, now.at[0].y, now.at[0].z, now.turn[0]);
		for (int i = 0; i < 2; i++) {
			// (the feet are set down after the arms: a leg is where they had it a frame ago)
			Vector3f at = track.hip[i].add(now.at[LEFT + 1 + i], HIP);
			Quaternionf turn = track.stood[i].mul(now.turn[LEFT + 1 + i], THIGHS);
			Quaternionf below = SHINS.set(turn).rotateX((i == 0 ? rig.rightLeg.bend : rig.leftLeg.bend) + track.knee[i]);
			Vector3f knee = turn.transform(KNEE.set(0.0F, BodyRig.KNEE, 0.0F)).sub(below.transform(POINT.set(0.0F, BodyRig.KNEE, 0.0F))).add(at);
			BODY[2 + 2 * i].set(THIGH, at.x, at.y, at.z, turn);
			BODY[3 + 2 * i].set(SHIN, knee.x, knee.y, knee.z, below);
		}
		return BODY;
	}

	/** Once the arms are as they'll be drawn: a weapon in one hand turned in the fist out of the body and the floor (one in both was brought out before). */
	static void turn(Track track, PoseEase.Parts now, SwingPose.@Nullable Posed held, float age, float[] chest, float[] head) {
		if (held == null || track.laid || both(held) || held.shieldSide != 0 || held.hold == BodyRig.Grip.FISTS) {
			return;
		}
		BodyRig rig = held.rig;
		SHAFT.hand = held.hand;
		if (reach != null) {
			SHAFT.clear(track.shaft, age, rig.grip, rig.blade, reach, in(track, now, rig, chest, head), floor, null, blow);
		}
		if (secondReach != null && rig.second != null) {
			SHAFT.clear(track.secondShaft, age, rig.offGrip, rig.offBlade, secondReach, in(track, now, rig, chest, head), floor, null, blow);
		}
	}

	/** A weapon drawn off the rig: how it was last, and how far that was from the pose after. */
	private static final class Blade {
		final Vector3f at = new Vector3f(), atOff = new Vector3f();
		final Quaternionf turn = new Quaternionf(), turnOff = new Quaternionf();
		/** How far it turned in the last step it was drawn with, and how long that took (ticks; 0 for unknown). */
		private final Quaternionf step = new Quaternionf();
		private float seen = Float.NaN, took;
		/** Whether it was drawn so before the change of pose going on. */
		boolean eased;

		void changed(Vector3f grip, Quaternionf blade, boolean same, float age) {
			this.eased = same && Math.abs(age - this.seen) <= LOST;
			this.at.sub(grip, this.atOff);
			this.turnOff.set(blade).conjugate().premul(this.turn);
			PoseEase.on(this.turnOff, this.step, age - this.seen, this.took);
		}

		void drawn(Vector3f grip, Quaternionf blade, float age) {
			this.at.set(grip);
			this.step.set(this.turn).conjugate().premul(blade);
			float passed = age - this.seen;
			this.took = passed > 0.0F && passed <= LOST ? passed : 0.0F;
			this.turn.set(blade);
			this.seen = age;
		}

		void ease(Quaternionf blade, float left) {
			blade.premul(EASED.identity().slerp(this.turnOff, left)).normalize();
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
	 * {@code goesOn}: a change of pose is going on and will be this frame: {@link #carry} lays both arms on the weapon then, and that's enough.
	 */
	static void solve(Track track, PoseEase.Parts now, SwingPose.@Nullable Posed held, SwingPose.@Nullable Posed fight, boolean folds, boolean goesOn, float age, float[] chest,
		float[] head, float[] right, float[] left) {
		body(now, chest, head);
		limbs(now, fight, track, right, left);
		track.before.set(track.hands);
		track.shaftBefore.set(track.shaft);
		// (arms that can't fold are laid on it too, as near as they come)
		track.laid = held != null && both(held);
		HANDS.straight = !folds;
		if (track.laid && goesOn && track.blade.eased) {
			track.grip.set(held.rig.grip);
			track.line.set(held.rig.blade);
		} else if (track.laid) {
			onto(track, now, held, age, chest, head, 0.0F, null);
		} else {
			if (held != null && held.hold == BodyRig.Grip.HAFT) {
				aside(now, main(held) == RIGHT ? ONE : OTHER);
			}
			clear(now, held, fight);
			if (held != null && held.hold != BodyRig.Grip.FISTS) {
				int main = main(held);
				inFist(now, main, main == RIGHT ? right : left, held, held.rig.grip, held.rig.blade);
				if (held.rig.second != null) {
					inFist(now, RIGHT + LEFT - main, main == RIGHT ? left : right, held, held.rig.offGrip, held.rig.offBlade);
				}
			}
		}
	}

	/** How far to its own side, and ahead, the one hand on a haft goes ({@link #aside}, pixels). */
	private static final float ASIDE = 7.0F, ONWARD = 3.0F;
	/** So far off its fist a weapon may stay (pixels). */
	private static final float NEARLY = 0.6F;

	/** A haft's clips have the fist before the belly, for the second hand to help it: with the other hand full it holds the haft at its own side. */
	private static void aside(PoseEase.Parts now, ArmClear.Limb limb) {
		Vector3f from = limb.turn.transform(FROM.set(0.0F, BodyRig.FIST, 0.0F)), to = now.turn[1].transform(INWARD.set(limb.side * ASIDE, 0.0F, -ONWARD)).add(from);
		limb.turn.premul(ROUND.rotationTo(from, to)).normalize();
	}

	/** A weapon in one hand is where that fist is: a clip made for two hands, or for a wider arm, has it short of there or beside it. */
	private static void inFist(PoseEase.Parts now, int arm, float[] box, SwingPose.Posed held, Vector3f grip, Quaternionf blade) {
		BodyRig.Grip hold = held.hold;
		float along = hold.main() - hold.drawn() + (hold == BodyRig.Grip.HILT ? 0.0F : held.pose[com.jaymospowers.fight.anim.BodyClips.BRACE] * 6.0F);
		Vector3f miss = OTHERS.set(now, arm, box, 0.0F).at.sub(blade.transform(POINT.set(0.0F, 0.0F, -along))).sub(grip);
		float far = miss.length();
		if (far > NEARLY) {
			grip.fma(1.0F - NEARLY / far, miss);
		}
	}

	private static Vector3f shoulder(ArmClear.Limb limb, Vector3f into) {
		return limb.turn.transform(into.set((limb.box[0] + limb.box[3]) * 0.5F, 0.0F, 0.0F)).add(limb.x, limb.y, limb.z);
	}

	/** Both arms on the weapon where the rig has it by now. */
	private static void onto(Track track, PoseEase.Parts now, SwingPose.Posed held, float age, float[] chest, float[] head, float left, @Nullable Vector3f from) {
		ArmClear.Limb mine = main(held) == RIGHT ? ONE : OTHER, others = main(held) == RIGHT ? OTHER : ONE;
		track.grip.set(held.rig.grip);
		track.line.set(held.rig.blade);
		SHAFT.hand = HANDS.hand = held.hand;
		float out = 0.0F;
		if (reach != null) {
			BodyRig.Grip hold = held.hold;
			TurnedBox[] body = in(track, now, held.rig, chest, head);
			// (the weapon goes out through the hands along its own line, and they stay)
			out = SHAFT.out(track.shaft, age, held.rig.grip, held.rig.blade, reach, body[0], hold.off() - hold.drawn(), blow);
			held.rig.grip.add(held.rig.blade.transform(POINT.set(0.0F, 0.0F, -out)));
			shoulder(mine, ON.main);
			shoulder(others, ON.other);
			SHAFT.clear(track.shaft, age, held.rig.grip, held.rig.blade, reach, body, floor,
				ON.set(mine.side, now.turn[1], hold.main() - hold.drawn() - out, hold.off() - hold.drawn() - out), blow);
		}
		Vector3f way = ahead(now);
		held.rig.grip.fma(HANDS.lay(track.hands, age, CLEAR, mine, others, held.rig.grip, held.rig.blade, way, now.turn[1], held.hold,
			held.pose[com.jaymospowers.fight.anim.BodyClips.BRACE], out, left, from, reach), way);
		if (reach != null) {
			NEAR[0] = BODY[0].set(chest, now.at[1].x, now.at[1].y, now.at[1].z, now.turn[1]);
			NEAR[1] = BODY[1].set(head, now.at[0].x, now.at[0].y, now.at[0].z, now.turn[0]);
			HANDS.boxes(NEAR, 2);
			SHAFT.roll(track.shaft, age, held.rig.grip, held.rig.blade, reach, NEAR, NEAR.length, blow);
		}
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
		float age, float[] chest, float[] head, float[] right, float[] leftArm) {
		if (held == null) {
			track.blade.eased = track.second.eased = false;
			return false;
		}
		BodyRig rig = held.rig;
		if (changed) {
			track.blade.changed(track.laid ? track.grip : rig.grip, track.laid ? track.line : rig.blade, track.main == main(held), age);
			track.second.changed(rig.offGrip, rig.offBlade, track.main == main(held), age);
		}
		if (!track.blade.eased || !track.laid) {
			// (one that comes from a hand hanging goes on with the fist)
			track.laid = false;
			return false;
		}
		rig.grip.set(track.grip).fma(left, track.blade.atOff);
		rig.blade.set(track.line);
		track.blade.ease(rig.blade, left);
		track.hands.set(track.before);
		track.shaft.set(track.shaftBefore);
		body(now, chest, head);
		limbs(now, fight, track, right, leftArm);
		onto(track, now, held, age, chest, head, left, changed ? track.other : null);
		return true;
	}

	/** Once the arms and the weapon are as they'll be drawn; {@code bends}: how far each elbow is folded. */
	static void drawn(Track track, PoseEase.Parts now, SwingPose.@Nullable Posed held, float age, float[] bends, float[] right, float[] left) {
		if (held == null || age == track.blade.seen) {
			return;
		}
		int main = main(held), other = RIGHT + LEFT - main;
		track.main = main;
		track.blade.drawn(track.laid ? track.grip : held.rig.grip, track.laid ? track.line : held.rig.blade, age);
		if (held.rig.second != null) {
			track.second.drawn(held.rig.offGrip, held.rig.offBlade, age);
		}
		track.other.set(OTHERS.set(now, other, other == RIGHT ? right : left, bends[other - RIGHT]).at).sub(held.rig.grip).rotate(ROUND.set(held.rig.blade).conjugate());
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
			Hand was = SOLVED.set(solved, main, main == RIGHT ? right : leftArm, fists ? 0.0F : track.fold[main - RIGHT]),
				is = DRAWN.set(now, main, main == RIGHT ? right : leftArm, bends[main - RIGHT]);
			if (both) {
				Hand place = PLACE.set(solved, other, other == RIGHT ? right : leftArm, track.fold[other - RIGHT]);
				Hand hand = OTHERS.set(now, other, other == RIGHT ? right : leftArm, bends[other - RIGHT]);
				was.taken(is, place.at);
				Vector3f from = FROM.set(hand.at).sub(now.at[other]), to = place.at.sub(now.at[other]);
				if (to.lengthSquared() > 1.0F && from.lengthSquared() > 1.0F) {
					now.turn[other].premul(EASED.identity().slerp(ROUND.rotationTo(from, to), 1.0F - left)).normalize();
				}
				// (and the shoulder after it, for what the arm is short or long, but not into the chest)
				Vector3f miss = place.at.add(now.at[other]).sub(OTHERS.set(now, other, other == RIGHT ? right : leftArm, bends[other - RIGHT]).at).mul(1.0F - left);
				Vector3f inward = now.turn[1].transform(INWARD.set(other == RIGHT ? 1.0F : -1.0F, 0.0F, 0.0F));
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
				Hand off = PLACE.set(solved, other, other == RIGHT ? right : leftArm, 0.0F), on = OTHERS.set(now, other, other == RIGHT ? right : leftArm, bends[other - RIGHT]);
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

	/** Both arms of a pose that isn't the fight's out of its own chest and head, each to the side it's on. */
	static void apart(PoseEase.Parts now, float[] chest, float[] head, float[] right, float[] left) {
		body(now, chest, head);
		limb(ONE, now, RIGHT, right, 0.0F);
		limb(OTHER, now, LEFT, left, 0.0F);
		CLEAR.swing(ONE);
		CLEAR.swing(OTHER);
		CLEAR.cross(ONE, OTHER);
		take(now);
	}

	private static Vector3f ahead(PoseEase.Parts now) {
		return now.turn[1].transform(AHEAD.set(0, 0, -1));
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

		private final Vector3f fore = new Vector3f();
		private final Quaternionf round = new Quaternionf();

		Hand set(PoseEase.Parts parts, int arm, float[] box, float bend) {
			return set(parts.at[arm], parts.turn[arm], (box[0] + box[3]) * 0.5F, bend);
		}

		/** At the end of an arm at {@code shoulder}, turned by {@code arm}, whose middle is {@code middle} off it (pixels) and whose elbow is folded by {@code bend}. */
		Hand set(Vector3f shoulder, Quaternionf arm, float middle, float bend) {
			this.turn.set(arm).rotateX(-bend);
			arm.transform(this.at.set(middle, BodyRig.ELBOW, 0.0F)).add(shoulder);
			this.at.add(this.turn.transform(this.fore.set(0.0F, BodyRig.FIST - BodyRig.ELBOW, 0.0F)));
			return this;
		}

		/** What turns this hand into {@code to} (good until it's asked again). */
		Quaternionf round(Hand to) {
			return this.round.set(this.turn).conjugate().premul(to.turn);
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
