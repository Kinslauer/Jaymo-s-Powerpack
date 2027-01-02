package com.jaymoskitchen.pw.client.combat;

import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The feet of a body that stands: each stays where it was put down on the ground, whatever the body over it does, until its pose has it
 * somewhere else; then it takes a short step there, one foot at a time. And no foot goes under the ground: as the hips sink, the knees give.
 * Drawing only; the body itself is where the pose has it.
 */
final class FootHold {
	/** So far from where it's put down a foot may be wanted before it steps; so far that it doesn't wait for the other one (pixels). */
	private static final float STRIDE = 2.0F, FAR = 5.0F;
	/** How long a step takes (ticks) on a straight leg and on one that is folded already, how high it goes (pixels), and how long a leg whose foot isn't held any longer takes to go back to its pose (ticks). */
	private static final float STEP = 5.0F, CROUCHED = 7.0F, RISE = 1.6F, LIFTS = 2.3F, LETS = 5.0F;
	/** A foot this far over toward the other leg steps whatever that one does (pixels); so far ahead of a body that turns or goes on it's put down at the most (pixels), for so long (ticks). */
	private static final float CROSSES = 0.4F, LEAD = 1.8F, LEADS = 2.0F;
	/** So deep in the other foot, and so much deeper than its pose has it, a foot steps out of it (pixels). */
	private static final float CROWDS = 0.4F;
	/** The share of a step at either end in which the foot only goes up, or down. */
	private static final float EARLY = 0.2F;
	/** This far through a step the foot comes down where it was wanted then. */
	private static final float AIMED = 0.9F;
	/** How fast a knee folds for it, on top of its pose (radians a tick): a straight one, one that is folded already, and one in a step that its pose takes. */
	private static final float FOLDS = 0.25F, BENDS = 0.5F, STRIDES = 0.6F;
	/** How fast a knee unfolds as its foot is put down after a walk or a lunge (radians a tick). */
	private static final float LANDS = 0.35F;
	/** From its hip this far over the sole a leg counts as folded, and from this far as straight (pixels). */
	private static final float FOLDED = 11.0F, STRAIGHT = 12.0F;
	/** A pose that has a foot this far off the ground lifts it (pixels). */
	private static final float LIFTED = 0.8F;
	/** Half a leg, half its thickness, and how far a sole's edge, or the sole, may be under before the knee gives (pixels). */
	private static final float HALF = 6.0F, SOLE = 2.0F, EDGE = 0.3F, UNDER = 0.2F;
	/** The hip of a straight leg never goes up further than this for a foot that's lifted, and about half of it for a step (pixels). */
	private static final float GIVES = 1.8F;
	/** How much of its lift a stiff leg keeps in a crouch, which has the hips this far back (pixels). */
	private static final float SHUFFLES = 0.5F, CROUCHES = 4.0F;
	/** How fast a foot that its pose steps with leaves where it was kept for where the pose has it (shares a tick). */
	private static final float STEPS = 0.5F;
	/** Further than this it isn't the same place any more: carried off, not stood (pixels); not seen for this long (ticks), a body starts afresh. */
	private static final float AWAY = 16.0F, LOST = 3.0F;

	/** So long after a body has set off (ticks) a foot may still be where it stood, until it's so far behind its hip (pixels), or its pose swings it on: so much faster than the body goes (its share, and blocks a tick). */
	private static final float SETS_OFF = 6.0F, BEHIND = 7.0F, SWINGS = 0.25F, SWINGS_BY = 0.02F;
	/** Further than this from where such a pose has it a foot that's let go is lifted there (pixels). */
	private static final float PUTS = 1.0F;
	/** How far the knee of a foot that was left behind folds as it comes after (radians), and how far its hip gives (pixels). */
	private static final float COMES = 0.6F, COMES_UP = 1.6F;
	/** A walk under this pace (the limbs' own, as the game has it) stands; one that's stopping, its pace down by more than such a share a tick, does as soon as its body goes no faster than this (blocks a tick). */
	private static final float STANDS = 0.05F, STOPS = 0.05F, SLOWS = 0.15F;

	/** A body: where each foot is put down (the world, blocks), the step it's taking, and when it was last seen. */
	static final class Track {
		private final double[] x = new double[2], z = new double[2], fromX = new double[2], fromZ = new double[2], toX = new double[2], toZ = new double[2];
		private final float[] step = {-1.0F, -1.0F};
		private float seen = Float.NaN;
		private boolean anew;
		private final float[] more = new float[2];
		/** How far the knee of a foot that comes after is folded for that. */
		private final float[] lifts = new float[2];
		/** The pose that lets its feet go has them on the ground as well. */
		boolean sets;
		/** How each leg was last turned out of its pose, and how much of that is left since its foot was let go (1 to 0). */
		private final Quaternionf[] round = {new Quaternionf(), new Quaternionf()};
		private final float[] left = new float[2];
		/** Where each foot was wanted last. */
		private final double[] wantX = new double[2], wantZ = new double[2];
		private final boolean[] held = new boolean[2];
		/** How far each knee was folded when last drawn, and whether its foot has yet to be put down after the body went. */
		private final float[] knee = new float[2];
		private final boolean[] lands = new boolean[2];
		/** Whether its pose was stepping with it. */
		private final boolean[] steps = new boolean[2];
		/** How long it has been walking (ticks), its pace and where it was; and each foot that stays as it sets off, where its pose had it from its hip, and the hip. */
		private float walks = SETS_OFF, pace, asked = Float.NaN;
		private double bodyX, bodyZ;
		private boolean stands;
		private final boolean[] stays = new boolean[2], comes = new boolean[2];
		private final double[] fromHipX = new double[2], fromHipZ = new double[2], hipX = new double[2], hipZ = new double[2];

		/** Where foot {@code i} is put down in the world. */
		double x(int i) {
			return this.x[i];
		}

		double z(int i) {
			return this.z[i];
		}

		/** Whether a foot is away from where its pose has it. */
		boolean holds() {
			return this.held[0] || this.held[1] || setsOff();
		}

		/** Whether a body whose limbs go at {@code pace} stands or is coming to a stand. */
		boolean slows(float pace) {
			return pace < STANDS || pace < this.pace;
		}

		/** It has just set off, with a foot that may still be where it stood. */
		boolean setsOff() {
			return this.walks > 0.0F && this.walks < SETS_OFF && (this.stays[0] || this.stays[1]);
		}

		/** Nothing is asked of it: the next frame that does starts afresh. */
		void leave() {
			this.seen = Float.NaN;
			this.stays[0] = this.stays[1] = false;
			this.held[0] = this.held[1] = this.steps[0] = this.steps[1] = false;
			this.left[0] = this.left[1] = this.more[0] = this.more[1] = this.lifts[0] = this.lifts[1] = 0.0F;
		}
	}

	/** How far the right and the left knee are folded for it. */
	final float[] fold = new float[2];

	private final Matrix4f back = new Matrix4f();
	private final Vector3f foot = new Vector3f(), to = new Vector3f(), is = new Vector3f(), up = new Vector3f();
	private final Quaternionf shin = new Quaternionf(), onto = new Quaternionf();

	/** Before the legs of a frame at {@code now} (ticks); the ticks since the last one. */
	static float start(Track track, float now) {
		float passed = now - track.seen;
		track.anew = !(passed >= 0.0F && passed <= LOST);
		track.seen = now;
		return track.anew ? 0.0F : passed;
	}

	/** Whether the body, if it {@code may}, stands, at {@code x}, {@code z} in the world with its limbs going at {@code pace}; asked once a frame, before {@link #start}. */
	static boolean stands(Track track, boolean may, float pace, double x, double z, float now) {
		float passed = now - track.asked;
		if (passed == 0.0F) {
			return track.stands;
		}
		boolean known = passed > 0.0F && passed <= LOST;
		double goX = x - track.bodyX, goZ = z - track.bodyZ;
		// (a slow walk that goes on as it is keeps its pace)
		track.stands = may && (pace < STANDS || known && Math.sqrt(goX * goX + goZ * goZ) < STOPS * passed && pace < track.pace * (1.0F - SLOWS * passed));
		if (track.stands) {
			track.walks = 0.0F;
		} else {
			track.walks = known && may ? Math.min(SETS_OFF, track.walks + passed) : SETS_OFF;
		}
		track.asked = now;
		track.pace = pace;
		track.bodyX = x;
		track.bodyZ = z;
		return track.stands;
	}

	/** Whether foot {@code i}, {@code off} (pixels) from where its pose has it and {@code high} over the ground there, stays where it stood as the body sets off. */
	private boolean stays(Track track, int i, Vector3f at, Matrix4f place, double eyeX, double eyeZ, double x, double z, float off, float high, float pixel, float passed, boolean stands) {
		place.transformPosition(this.is.set(at).div(16.0F));
		double hipX = eyeX + this.is.x, hipZ = eyeZ + this.is.z, goX = hipX - track.hipX[i], goZ = hipZ - track.hipZ[i], go = Math.sqrt(goX * goX + goZ * goZ),
			onX = x - hipX - track.fromHipX[i], onZ = z - hipZ - track.fromHipZ[i];
		track.hipX[i] = hipX;
		track.hipZ[i] = hipZ;
		track.fromHipX[i] = x - hipX;
		track.fromHipZ[i] = z - hipZ;
		if (stands || !track.stays[i]) {
			return track.stays[i] = false;
		}
		double behind = Math.hypot(track.x[i] - hipX, track.z[i] - hipZ) / pixel;
		return track.stays[i] = track.setsOff() && !track.anew && track.step[i] < 0.0F && behind < BEHIND && off < AWAY && high < BEHIND
			&& (go < 1.0E-4 || (onX * goX + onZ * goZ) / go < go * SWINGS + SWINGS_BY * passed || (x - hipX) * goX + (z - hipZ) * goZ > 0.0);
	}

	/**
	 * Leg {@code i} (0 the right) hanging at {@code at}, turned by {@code turn} (both changed to where it's drawn) and folded by {@code bend}.
	 * {@code floor}: how far down the model the ground is (pixels); {@code place}: the model in the world, seen from {@code eyeX}, {@code eyeZ};
	 * {@code stands}: it isn't walking; {@code folds}: whether its knee can fold; {@code up}: how far off the ground its pose has it for a step the pose takes itself, or 0. Whether anything was changed; {@link #fold} has the knee.
	 */
	boolean leg(Track track, int i, Vector3f at, Quaternionf turn, float bend, float floor, Matrix4f place, double eyeX, double eyeZ, boolean stands, boolean folds, float up, float passed) {
		sole(turn, bend, this.foot).add(at);
		float pixel = (float) Math.cbrt(Math.abs(place.determinant3x3())) / 16.0F;
		place.transformPosition(this.to.set(this.foot).div(16.0F));
		double x = eyeX + this.to.x, z = eyeZ + this.to.z;
		float high = floor - this.foot.y, rise = 0.0F;
		double offX = track.x[i] - x, offZ = track.z[i] - z;
		float off = (float) Math.sqrt(offX * offX + offZ * offZ) / pixel;
		if (track.anew || off > AWAY) {
			offX = offZ = 0.0;
			off = 0.0F;
			track.step[i] = -1.0F;
		}
		// (how nearly straight the leg is, from its hip to where its foot is)
		this.is.set(this.foot).sub(at);
		float straight = Mth.clamp((Math.min(this.is.y, floor + UNDER - at.y) - FOLDED) / (STRAIGHT - FOLDED), 0.0F, 1.0F),
			takes = Mth.lerp(straight, CROUCHED, STEP);
		boolean stays = stays(track, i, at, place, eyeX, eyeZ, x, z, off, high, pixel, passed, stands);
		if (stands || stays) {
			// (one that stays is left behind, its leg stretched)
			track.comes[i] = stays;
		}
		// (and the frame it comes down in)
		boolean steps = stands && (up > 0.0F || track.steps[i]);
		track.steps[i] = up > 0.0F;
		if (steps) {
			double share = track.anew ? 0.0 : Math.max(0.0F, 1.0F - STEPS * passed);
			offX = (track.x[i] - track.wantX[i]) * share;
			offZ = (track.z[i] - track.wantZ[i]) * share;
			track.step[i] = -1.0F;
			rise = up;
		} else if (!stays && (!stands || high - SOLE * leans(this.shin.set(turn).rotateX(bend)) > LIFTED)) {
			// (the leg goes over into its pose as it's turned and folded: the foot itself may be swinging fast by now)
			track.step[i] = -1.0F;
			track.lands[i] = true;
			if (track.sets && track.left[i] >= 1.0F && off > PUTS) {
				track.comes[i] = true;
			}
			float left = track.anew ? 0.0F : Math.max(0.0F, track.left[i] - passed / LETS), share = track.left[i] <= 0.0F ? 0.0F : left / track.left[i];
			track.left[i] = left;
			track.more[i] *= share;
			this.fold[i] = bend;
			track.lifts[i] = 0.0F;
			if (left <= 0.0F) {
				track.round[i].identity();
				track.knee[i] = bend;
				track.x[i] = x;
				track.z[i] = z;
				return track.held[i] = false;
			}
			this.fold[i] += track.more[i];
			if (track.comes[i]) {
				// (left behind, it comes after the body off the ground)
				float lifts = Mth.sin(Mth.PI * left);
				// (a knee that its pose folds already needs no more)
				track.lifts[i] = folds ? Math.max(0.0F, COMES - bend) * lifts : 0.0F;
				this.fold[i] += track.lifts[i];
				at.y -= COMES_UP * lifts;
			}
			track.knee[i] = this.fold[i];
			this.shin.identity().slerp(track.round[i], share, track.round[i]);
			turn.premul(track.round[i]).normalize();
			sole(turn, this.fold[i], this.foot).add(at);
			place.transformPosition(this.to.set(this.foot).div(16.0F));
			track.x[i] = eyeX + this.to.x;
			track.z[i] = eyeZ + this.to.z;
			return track.held[i] = true;
		} else if (!stays) {
			float across = across(place, (float) offX, (float) offZ) * (i == 0 ? 1.0F : -1.0F);
			if (track.step[i] < 0.0F && (off > STRIDE && (track.step[1 - i] < 0.0F || off > FAR) || across > CROSSES || crowds(track, i, turn, place, x, z, offX, offZ))) {
				track.step[i] = 0.0F;
				track.fromX[i] = x + offX;
				track.fromZ[i] = z + offZ;
			}
			if (track.step[i] >= 0.0F) {
				track.step[i] += passed / takes;
				// (it's off the ground before it goes anywhere, and there before it's down)
				float s = Math.min(1.0F, track.step[i]), part = Mth.clamp((s - EARLY) / (1.0F - 2.0F * EARLY), 0.0F, 1.0F), gone = part * part * (3.0F - 2.0F * part);
				if (part < AIMED) {
					// (where it'll be wanted once it's down, if the body goes on as it does)
					double ahead = track.anew || passed <= 0.0F ? 0.0 : (1.0F - s) * takes / passed + LEADS / passed, goX = (x - track.wantX[i]) * ahead, goZ = (z - track.wantZ[i]) * ahead;
					double most = LEAD * pixel / Math.max(1.0E-6, Math.sqrt(goX * goX + goZ * goZ));
					track.toX[i] = x + goX * Math.min(1.0, most);
					track.toZ[i] = z + goZ * Math.min(1.0, most);
				}
				offX = track.toX[i] + (track.fromX[i] - track.toX[i]) * (1.0F - gone) - x;
				offZ = track.toZ[i] + (track.fromZ[i] - track.toZ[i]) * (1.0F - gone) - z;
				if (!track.anew) {
					// (past the other foot, not through it)
					double wayX = x + offX - track.x[1 - i], wayZ = z + offZ - track.z[1 - i];
					float in = into(turn, place, (float) wayX, (float) wayZ) - CROWDS;
					if (in > 0.0F) {
						double by = Math.min(2.0, in / Math.max(0.5F, 2.0F * SOLE - CROWDS - in));
						offX += wayX * by;
						offZ += wayZ * by;
					}
				}
				// (higher on a straight leg: the toe of its leaning shin hung down to the ground)
				rise = Mth.lerp(straight, RISE, LIFTS) * Mth.square(Mth.sin(Mth.PI * s));
				if (s >= 1.0F) {
					track.step[i] = -1.0F;
				}
			}
			track.stays[i] = track.step[i] < 0.0F;
		}
		track.wantX[i] = x;
		track.wantZ[i] = z;
		track.x[i] = x + offX;
		track.z[i] = z + offZ;
		this.fold[i] = bend;
		// (a foot set down again before it got there has its knee folded for that still)
		float was = track.more[i] + track.lifts[i];
		track.lifts[i] = 0.0F;
		track.more[i] = 0.0F;
		track.held[i] = offX * offX + offZ * offZ >= 1.0E-8;
		if (!steps && !track.held[i] && high >= -UNDER && rise <= 0.0F && was == 0.0F) {
			track.left[i] = 0.0F;
			track.round[i].identity();
			// (drawn as its pose has it: it unfolds from there, not from how it was before the body last went)
			track.knee[i] = bend;
			return false;
		}
		this.shin.set(turn).conjugate();
		this.to.add((float) offX, 0.0F, (float) offZ);
		this.back.set(place).invert().transformPosition(this.to).mul(16.0F);
		float quick = (steps ? STRIDES : Mth.lerp(straight, BENDS, FOLDS)) * passed;
		if (!folds) {
			// (a stiff leg is lifted at the hip; crouched the chest is right over it, and it only shuffles)
			rise *= Mth.lerp(Mth.clamp(at.z / CROUCHES, 0.0F, 1.0F), 1.0F, SHUFFLES);
			at.y -= rise;
		} else if (!steps && rise > 0.0F) {
			// (and one that folds a little: it would fold very far for the least lift of its foot; one that's folded has the trunk close over it)
			at.y -= rise * GIVES / (rise + GIVES) * straight;
		}
		float y = (steps ? floor : stays ? floor + UNDER : Math.min(this.foot.y, floor + UNDER)) - rise;
		this.to.y = y;
		for (int n = 0; n < 3; n++) {
			this.is.set(this.to).sub(at);
			float far = this.is.length(), knee = bend;
			if (folds) {
				knee = far >= 2.0F * HALF ? 0.0F : 2.0F * (float) Math.acos(far / (2.0F * HALF));
				if (!track.anew) {
					// (a straight leg folds far for the least lift of its foot)
					knee = bend + Mth.clamp(knee - bend, was - Math.min(quick, FOLDS * passed), was + quick);
				}
			}
			if (folds && track.lands[i] && !track.anew) {
				float to = knee;
				knee = Mth.clamp(to, track.knee[i] - LANDS * passed, track.knee[i] + BENDS * passed);
				track.lands[i] = n < 2 || knee != to;
			}
			this.fold[i] = knee;
			// (the sole's edge is lower than its middle on a shin that leans)
			sole(turn, knee, this.foot);
			Quaternionf round = this.onto.rotationTo(this.foot, this.is);
			if (n == 2 || !folds) {
				track.more[i] = knee - bend;
				track.knee[i] = knee;
				turn.premul(round).normalize();
				track.round[i].set(turn).mul(this.shin);
				track.left[i] = 1.0F;
				break;
			}
			this.to.y = Math.min(y, floor - Math.max(0.0F, SOLE * leans(round.mul(turn).rotateX(knee)) - EDGE) - rise);
		}
		return true;
	}

	/**
	 * Whether foot {@code i}, wanted at {@code x}, {@code z} and kept {@code offX}, {@code offZ} from there, is the one to go of two that have
	 * come to stand in each other: a body that turns brings its legs together, one before the other, with neither far from its place.
	 */
	private boolean crowds(Track track, int i, Quaternionf turn, Matrix4f place, double x, double z, double offX, double offZ) {
		int o = 1 - i;
		double otherX = track.x[o] - track.wantX[o], otherZ = track.z[o] - track.wantZ[o], off = offX * offX + offZ * offZ, other = otherX * otherX + otherZ * otherZ;
		if (track.anew || off < other || off == other && i == 1) {
			return false;
		}
		float in = into(turn, place, (float) (track.x[o] - x - offX), (float) (track.z[o] - z - offZ));
		return in > CROWDS && in > into(turn, place, (float) (track.wantX[o] - x), (float) (track.wantZ[o] - z)) + CROWDS;
	}

	/** How deep a sole turned by {@code turn} stands in one that's so far from it in the world (pixels). */
	private float into(Quaternionf turn, Matrix4f place, float x, float z) {
		float side = across(place, x, z), on = (x * place.m20() + z * place.m22()) * 16.0F
			/ (place.m20() * place.m20() + place.m21() * place.m21() + place.m22() * place.m22());
		Vector3f to = turn.transform(this.up.set(1.0F, 0.0F, 0.0F));
		float a = Math.abs(side * to.x + on * to.z), b = Math.abs(on * to.x - side * to.z);
		return 2.0F * SOLE - Math.max(a, b);
	}

	/** How far something that goes that way in the world goes to the model's own left (pixels). */
	private static float across(Matrix4f place, float x, float z) {
		return (x * place.m00() + z * place.m02()) * 16.0F / (place.m00() * place.m00() + place.m01() * place.m01() + place.m02() * place.m02());
	}

	/** How much lower than its middle the lowest corner of the sole is under a shin turned by {@code shin} (in halves of its width). */
	private float leans(Quaternionf shin) {
		return Math.abs(shin.transform(this.up.set(1.0F, 0.0F, 0.0F)).y) + Math.abs(shin.transform(this.up.set(0.0F, 0.0F, 1.0F)).y);
	}

	/** The middle of the sole from the hip of a leg turned by {@code turn} with its knee folded by {@code bend}. */
	private static Vector3f sole(Quaternionf turn, float bend, Vector3f into) {
		return turn.transform(into.set(0.0F, HALF + HALF * Mth.cos(bend), HALF * Mth.sin(bend)));
	}
}
