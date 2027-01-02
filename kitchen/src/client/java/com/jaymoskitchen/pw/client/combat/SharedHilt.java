package com.jaymoskitchen.pw.client.combat;

import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * A finisher whose two hands hold one thing: straight arms that meet over the head or across the chest go through the head, and can't go wide
 * without the hands coming off the hilt. So the whole of it gives a little: the head goes back (the chin up) and aside, the shoulders come up,
 * the elbows fold outward, and the hilt itself moves a little, both fists with it, the weapon turned as the move has it. How much of each is
 * looked for once for a move, away from the render thread ({@link #work}), for all its ticks together, so nothing of it comes at once; at a blow
 * the hilt stays where the move has it. Only what's drawn.
 */
public final class SharedHilt {
	/** A move's pose at a tick: the right arm's and the left arm's x, y and z turns, the head's tip (radians), and the grip (degrees). */
	@FunctionalInterface
	public interface Arms {
		float[] at(float t);
	}

	/** From here on a move tells where its legs are ({@code KneelWalk.legs}). */
	public static final int LEGS = 8;

	/**
	 * What gives: the head's tip and its turn aside (radians), how far it goes up, where the hilt goes (x, y and z), how far the shoulders come up
	 * and out (pixels), and how far either elbow is turned about the line from its shoulder to its fist (radians).
	 */
	private static final int TIP = 0, ASIDE = 1, UP = 2, HILT = 3, RAISED = 6, WIDE = 7, ELBOWS = 8, COUNT = 10;
	private static final float ELBOW = 4.0F, FIST = 10.0F, FORE = FIST - ELBOW;
	/** An arm this long is straight (pixels, from the shoulder to the fist, whose middle is {@code middle} off it: the square of that comes to this). */
	private static final float STRAIGHT = FIST * FIST;

	private final int ticks;
	private final @Nullable Arms arms;
	private final int[] blows;
	private final float @Nullable [] across;
	/** Of every tick, all that gives; null till it's worked out. */
	private volatile float @Nullable [] table;
	/** For one that's broken off: how long it stays as it was, and as long again till there's nothing of it. */
	private final float settles;

	/** What a greatsword has across it, its guard, and a hammer, its head, from the hand that holds it (pixels, up the weapon and its edge ahead): far wider than the rest. */
	public static final float[] GUARD = {-1.4F, 5.9F, -7.4F, 1.0F, 11.0F, 8.3F}, HAMMER = {-1.5F, 4.3F, -3.0F, 1.5F, 10.5F, 3.0F};

	/** {@code blows}: at which ticks it strikes; {@code across}: what the thing in its hands has across it, or null. */
	public SharedHilt(float end, int[] blows, float @Nullable [] across, Arms arms) {
		this.across = across;
		this.arms = arms;
		this.blows = blows;
		this.ticks = Mth.ceil(end) + 1;
		this.settles = 0.0F;
	}

	private SharedHilt(float[] as, float settles) {
		this.arms = null;
		this.blows = new int[0];
		this.across = null;
		this.ticks = 1;
		this.settles = settles;
		this.table = as;
	}

	/** Looks for it: some hundredths of a second for a move. */
	public void work() {
		if (this.table == null && this.arms != null) {
			this.table = new Search(this.arms, this.ticks, this.blows, this.across).find();
		}
	}

	public boolean ready() {
		return this.table != null;
	}

	/** What's left of it in a move broken off at tick {@code t}: that stays so for {@code by} ticks and is gone after as many more. Null if there's none. */
	public @Nullable SharedHilt settling(float t, float by) {
		if (this.table == null) {
			return null;
		}
		float[] as = new float[COUNT];
		for (int j = 0; j < COUNT; j++) {
			as[j] = at(t, j);
		}
		return new SharedHilt(as, by);
	}

	private float at(float t, int j) {
		float[] table = this.table;
		if (this.settles > 0.0F) {
			float left = 1.0F - Mth.clamp((t - this.settles) / (this.settles - 1.0F), 0.0F, 1.0F);
			return table[j] * left * left * (3.0F - 2.0F * left);
		}
		float i = Mth.clamp(t, 0.0F, this.ticks - 1.0F);
		int from = (int) i;
		return Mth.lerp(i - from, table[COUNT * from + j], table[COUNT * Math.min(from + 1, this.ticks - 1) + j]);
	}

	// ---- laid on a body ------------------------------------------------------------------------------------------------------

	// (the render thread's own, used over and over)
	private static final Arm LAID = new Arm();
	private static final Quaternionf KEYED = new Quaternionf(), HAND = new Quaternionf();
	private static final Vector3f MOVED = new Vector3f(), SHOULDER = new Vector3f(), SPOT = new Vector3f();

	/** The head of a body in the move at tick {@code t}. */
	public void head(float t, boolean rightHanded, Vector3f at, Quaternionf turn) {
		at.y -= at(t, UP);
		turn.rotateX(at(t, TIP)).rotateLocalY(rightHanded ? at(t, ASIDE) : -at(t, ASIDE));
	}

	/**
	 * The right arm ({@code side} -1) or the left (1) of a body in the move at tick {@code t}, its shoulder and its turn as the move has them;
	 * {@code middle}: where the arm's middle is beside its shoulder. {@code held}: the turn (x, y, z, w) and the way (x, y, z, blocks) from where
	 * a straight arm so turned would hold a thing to where it's held, at {@code of} and on.
	 *
	 * @return how far the elbow is folded, the fist ahead (radians)
	 */
	public float arm(float t, boolean rightHanded, int side, Vector3f shoulder, Quaternionf turn, float middle, float[] held, int of) {
		float mirror = rightHanded ? 1.0F : -1.0F;
		int which = side < 0 == rightHanded ? 0 : 1;
		KEYED.set(turn);
		MOVED.set(mirror * at(t, HILT), at(t, HILT + 1), at(t, HILT + 2));
		SHOULDER.set(shoulder);
		float raised = at(t, RAISED), wide = at(t, WIDE);
		LAID.reach(KEYED, SHOULDER, MOVED, SPOT.set(side * wide, -raised, 0.0F), side, middle, mirror * at(t, ELBOWS + which));
		shoulder.set(LAID.shoulder);
		turn.set(LAID.turn);
		// (the hand's own frame, as the game's layer makes it: turned -90 about x and then 180 about y, and this far from the shoulder)
		HAND.rotationX(-Mth.HALF_PI).rotateY(Mth.PI);
		Vector3f hand = HAND.transform(SPOT.set(-side, 2.0F, -10.0F));
		float x = hand.x, y = hand.y, z = hand.z;
		Vector3f is = KEYED.transform(hand).add(SHOULDER).add(MOVED).sub(shoulder);
		turn.transformInverse(is).sub(x, y, z);
		HAND.transformInverse(is);
		held[of + 4] = is.x / 16.0F;
		held[of + 5] = is.y / 16.0F;
		held[of + 6] = is.z / 16.0F;
		KEYED.premul(LAID.round.set(turn).conjugate()).mul(HAND).premul(HAND.conjugate()).normalize();
		held[of] = KEYED.x;
		held[of + 1] = KEYED.y;
		held[of + 2] = KEYED.z;
		held[of + 3] = KEYED.w;
		return LAID.bend;
	}

	/** An arm folded at the elbow so that its fist is where it's wanted. */
	private static final class Arm {
		final Vector3f shoulder = new Vector3f();
		final Quaternionf turn = new Quaternionf();
		float bend;
		/** How much too far off the fist's place is (pixels). */
		float lacks;
		final Quaternionf round = new Quaternionf();
		private final Vector3f way = new Vector3f(), was = new Vector3f(), folded = new Vector3f();

		/** {@code keyed}: the straight arm at {@code shoulder}; its fist moves by {@code moved}, its shoulder by {@code by}, the elbow is turned by {@code about}. */
		void reach(Quaternionf keyed, Vector3f shoulder, Vector3f moved, Vector3f by, int side, float middle, float about) {
			keyed.transform(this.was.set(middle, FIST, 0.0F));
			this.way.set(this.was).add(moved).sub(by);
			this.shoulder.set(shoulder).add(by);
			float far = this.way.length(), most = (float) Math.sqrt(STRAIGHT + middle * middle);
			this.lacks = Math.max(0.0F, far - most);
			far = Math.min(far, most);
			float cos = Mth.clamp((far * far - middle * middle - ELBOW * ELBOW - FORE * FORE) / (2.0F * ELBOW * FORE), -1.0F, 1.0F);
			this.bend = (float) Math.acos(cos);
			// (where the fist of the folded arm is, the arm itself hanging: what the straight one's line has to be turned to first)
			this.folded.set(middle, ELBOW + FORE * cos, -FORE * (float) Math.sin(this.bend)).normalize();
			this.way.normalize();
			this.turn.rotationTo(this.was.normalize(), this.way).mul(keyed).mul(this.round.rotationTo(this.folded, this.was.set(middle, FIST, 0.0F).normalize()));
			this.turn.premul(this.round.rotationAxis(about, this.way));
		}
	}

	// ---- looked for ----------------------------------------------------------------------------------------------------------

	/** Goes over the move again and again, and at every tick tries a little more and a little less of each thing that gives. */
	private static final class Search {
		/** How far each is tried at first, the least and the most of it, how little of it is liked, and how little of a change from one tick to the next. */
		private static final float[] STEP = {0.105F, 0.105F, 0.25F, 0.4F, 0.4F, 0.4F, 0.3F, 0.25F, 0.175F, 0.175F},
			LEAST = {-1.31F, -0.785F, 0.0F, -2.0F, -2.0F, -4.0F, 0.0F, 0.0F, -2.6F, -2.6F}, MOST = {0.262F, 0.785F, 1.5F, 2.0F, 4.0F, 4.0F, 2.0F, 1.2F, 2.6F, 2.6F},
			LITTLE = {0.5F, 0.8F, 0.1F, 0.15F, 0.15F, 0.15F, 0.03F, 0.05F, 0.06F, 0.06F}, SMOOTH = {6.0F, 6.0F, 1.0F, 2.5F, 2.5F, 2.5F, 0.6F, 0.8F, 2.5F, 2.5F};
		/** At a blow the hilt's place is worth so much more. */
		private static final float STRIKES = 40.0F, STRIKES_ASIDE = 10.0F;
		/** So far a head or an elbow may turn in a tick (radians), and how much more than that is disliked. */
		private static final float QUICK = 0.3F, SUDDEN = 200.0F;
		private static final int ROUNDS = 60;
		/** Where it begins with the arms right up: the head's tip, and the rest. */
		private static final float BACK = -0.785F, HEAD_UP = 0.8F, DOWN = 1.0F, AHEAD = -3.0F, SHOULDERS_UP = 1.5F, SHOULDERS_OUT = 0.6F;
		/** The limbs' springs (PoseBlend's, as a finisher sets them), the arms' and the head's. */
		private static final float ARM = 240.0F * 1.6F, NECK = 90.0F * 1.6F, DAMPED = 2.0F * 0.62F;
		private static final int FINE = 7;
		/** The head, the chest, both upper arms, a forearm from its elbow down, and a blade from the hand on. */
		private static final float[] HEAD = {-4, -8, -4, 4, 0, 4}, HELMET = {-5, -9, -5, 5, 1, 5}, CHEST = {-4, 0, -2, 4, 12, 2}, FOREARM = {-2, 0, -2, 2, 6, 2}, BLADE = {-0.5F, 2, -1.5F, 0.5F, 24, 1.5F},
			LEG = {-2, 0, -2, 2, 6, 2}, LOW = {-0.5F, -3, -1.2F, 0.5F, 18, 1.2F};
		private static final float KNEE = 6.0F;
		private static final float[][] UPPER = {{-3, -2, -2, 1, 4, 2}, {-1, -2, -2, 3, 4, 2}};

		private final float[][] pose, give;
		private final boolean[] strikes;
		/** Of every tick both thighs and both shins. */
		private final TurnedBox[][] legs;
		private final float @Nullable [] across;
		private final TurnedBox head = new TurnedBox(), chest = new TurnedBox(), blade = new TurnedBox(), helmet = new TurnedBox();
		private final TurnedBox[] upper = {new TurnedBox(), new TurnedBox()}, fore = {new TurnedBox(), new TurnedBox()};
		private final Arm arm = new Arm();
		private final Quaternionf turn = new Quaternionf(), aside = new Quaternionf();
		private final Quaternionf[] keyed = {new Quaternionf(), new Quaternionf()};
		private final Vector3f at = new Vector3f(), moved = new Vector3f(), by = new Vector3f();

		Search(Arms arms, int ticks, int[] blows, float @Nullable [] across) {
			this.across = across;
			this.pose = new float[ticks][];
			this.give = new float[ticks][COUNT];
			this.strikes = new boolean[ticks];
			this.legs = new TurnedBox[ticks][4];
			this.chest.set(CHEST, 0.0F, 0.0F, 0.0F, this.turn);
			for (int blow : blows) {
				for (int t = blow; t <= blow + 1; t++) {
					if (t >= 0 && t < ticks) {
						this.strikes[t] = true;
					}
				}
			}
			float[] now = arms.at(0.0F).clone(), speed = new float[7];
			for (int t = 0; t < ticks; t++) {
				for (int i = 1; i <= FINE && t > 0; i++) {
					float[] to = arms.at(t - 1 + (float) i / FINE);
					for (int j = 0; j < 7; j++) {
						float stiff = j < 6 ? ARM : NECK, step = 0.05F / FINE;
						speed[j] += (stiff * (to[j] - now[j]) - DAMPED * (float) Math.sqrt(stiff) * speed[j]) * step;
						now[j] += speed[j] * step;
					}
					now[7] = to[7];
				}
				this.pose[t] = now.clone();
				legs(t, arms.at(t));
				begin(t);
			}
		}

		private void legs(int t, float[] pose) {
			for (int i = 0; i < 2; i++) {
				int of = LEGS + 8 * i;
				Quaternionf thigh = new Quaternionf(pose[of + 3], pose[of + 4], pose[of + 5], pose[of + 6]);
				this.legs[t][i] = new TurnedBox().set(LEG, pose[of], pose[of + 1], pose[of + 2], thigh);
				Vector3f knee = thigh.transform(this.at.set(0.0F, KNEE, 0.0F)).add(pose[of], pose[of + 1], pose[of + 2]);
				this.legs[t][2 + i] = new TurnedBox().set(LEG, knee.x, knee.y, knee.z, thigh.rotateX(pose[of + 7]));
			}
		}

		private void keyed(float[] pose) {
			for (int i = 0; i < 2; i++) {
				this.keyed[i].rotationZYX(pose[3 * i + 2], pose[3 * i + 1], pose[3 * i]);
			}
		}

		/** With the fists above the shoulders it begins with some of everything, so that it finds the way there. */
		private void begin(int t) {
			float[] pose = this.pose[t], give = this.give[t];
			keyed(pose);
			Vector3f fists = this.keyed[0].transform(this.at.set(-1.0F, FIST, 0.0F)).add(this.keyed[1].transform(this.moved.set(1.0F, FIST, 0.0F))).mul(0.5F);
			float much = Mth.clamp((-fists.y - 1.0F) / 6.0F, 0.0F, 1.0F);
			much *= much * (3.0F - 2.0F * much);
			give[TIP] = (BACK - pose[6]) * much;
			give[UP] = HEAD_UP * much;
			give[HILT + 1] = DOWN * much;
			give[HILT + 2] = AHEAD * much * Mth.clamp(1.0F + fists.z / 8.0F, 0.0F, 1.0F);
			give[RAISED] = SHOULDERS_UP * much;
			give[WIDE] = SHOULDERS_OUT * much;
		}

		float[] find() {
			int n = this.pose.length;
			for (int round = 0; round < ROUNDS; round++) {
				float fine = round < ROUNDS / 2 ? 1.0F : round < ROUNDS * 3 / 4 ? 0.5F : 0.2F;
				for (int i = 0; i < n; i++) {
					tick(round % 2 == 0 ? i : n - 1 - i, fine);
				}
			}
			float[] table = new float[COUNT * n];
			for (int t = 0; t < n; t++) {
				System.arraycopy(this.give[t], 0, table, COUNT * t, COUNT);
			}
			return table;
		}

		private void tick(int t, float fine) {
			float[] give = this.give[t];
			float in = in(t, give);
			for (int j = 0; j < COUNT; j++) {
				float was = give[j], best = was, bestIn = in, least = in + dislike(t, j, was);
				for (int way = -2; way <= 2; way++) {
					float to = Mth.clamp(was + (Math.abs(way) == 2 ? 1.5F : 1.0F) * way * STEP[j] * fine, LEAST[j], MOST[j]);
					if (to == was) {
						continue;
					}
					give[j] = to;
					float deep = in(t, give), all = deep + dislike(t, j, to);
					if (all < least - 1.0E-5F) {
						least = all;
						best = to;
						bestIn = deep;
					}
				}
				give[j] = best;
				in = bestIn;
			}
		}

		private float dislike(int t, int j, float value) {
			float before = t > 0 ? this.give[t - 1][j] : 0.0F, after = t < this.give.length - 1 ? this.give[t + 1][j] : value;
			return LITTLE[j] * value * value * (!this.strikes[t] ? 1.0F : j == HILT ? STRIKES_ASIDE : j == HILT + 1 || j == HILT + 2 ? STRIKES : 1.0F)
				+ SMOOTH[j] * ((value - before) * (value - before) + (value - after) * (value - after)) + sudden(j, value - before) + sudden(j, value - after);
		}

		/** The head and the elbows go round no faster than they can be seen to: how badly this much of it in a tick does. */
		private static float sudden(int j, float by) {
			float more = j == TIP || j == ASIDE || j >= ELBOWS ? Math.abs(by) - QUICK : 0.0F;
			return more <= 0.0F ? 0.0F : SUDDEN * more * more;
		}

		/** How badly things are in each other. */
		private float in(int t, float[] give) {
			float[] pose = this.pose[t];
			TurnedBox[] legs = this.legs[t];
			keyed(pose);
			this.head.set(HEAD, 0.0F, -give[UP], 0.0F, this.turn.rotationY(give[ASIDE]).rotateX(pose[6] + give[TIP]));
			this.moved.set(give[HILT], give[HILT + 1], give[HILT + 2]);
			float lacks = 0.0F, sum = 0.0F;
			for (int i = 0; i < 2; i++) {
				int side = i * 2 - 1;
				this.arm.reach(this.keyed[i], this.at.set(side * 5.0F, 2.0F, 0.0F), this.moved, this.by.set(side * give[WIDE], -give[RAISED], 0.0F), side, side, give[ELBOWS + i]);
				lacks = Math.max(lacks, this.arm.lacks);
				Vector3f from = this.arm.shoulder;
				this.upper[i].set(UPPER[i], from.x, from.y, from.z, this.arm.turn);
				Vector3f elbow = this.arm.turn.transform(this.at.set(side, ELBOW, 0.0F)).add(from);
				this.fore[i].set(FOREARM, elbow.x, elbow.y, elbow.z, this.turn.set(this.arm.turn).rotateX(-this.arm.bend));
				sum += bad(TurnedBox.into(this.head, this.upper[i]), 0.2F) + bad(TurnedBox.into(this.head, this.fore[i]), 0.2F)
					+ 0.5F * bad(TurnedBox.into(this.chest, this.fore[i]), 0.3F);
				for (TurnedBox leg : legs) {
					sum += bad(TurnedBox.into(leg, this.fore[i]), 0.3F);
				}
			}
			this.turn.set(this.keyed[0]).rotateX(-Mth.HALF_PI).rotateY(Mth.PI);
			Vector3f grip = this.turn.transform(this.at.set(1.0F, 2.0F, -10.0F)).add(-5.0F, 2.0F, 0.0F).add(this.moved);
			this.blade.set(BLADE, grip.x, grip.y, grip.z, this.turn.rotateX(-pose[7] * Mth.DEG_TO_RAD));
			sum += bad(TurnedBox.into(this.head, this.blade), 0.1F) + 0.6F * (bad(TurnedBox.into(this.fore[0], this.fore[1]), 0.3F)
				+ bad(TurnedBox.into(this.upper[0], this.fore[1]), 0.3F) + bad(TurnedBox.into(this.fore[0], this.upper[1]), 0.3F) + bad(lacks, 0.1F));
			this.blade.set(LOW, grip.x, grip.y, grip.z, this.turn);
			for (TurnedBox leg : legs) {
				sum += bad(TurnedBox.into(leg, this.blade), 0.1F);
			}
			if (this.across != null) {
				// (clear of a helmet too)
				this.helmet.set(HELMET, 0.0F, -give[UP], 0.0F, this.aside.rotationY(give[ASIDE]).rotateX(pose[6] + give[TIP]));
				this.blade.set(this.across, grip.x, grip.y, grip.z, this.turn);
				sum += bad(TurnedBox.into(this.helmet, this.blade), 0.1F);
			}
			return 4.0F * sum;
		}

		/** This deep only touches, and more is worse and worse. */
		private static float bad(float deep, float touches) {
			float more = deep - touches;
			return more <= 0.0F ? 0.0F : more * more + 0.3F * more;
		}
	}
}
