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
	private static final float STEP = 5.0F, CROUCHED = 7.0F, RISE = 1.6F, LETS = 5.0F;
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
	/** From its hip this far over the sole a leg counts as folded, and from this far as straight (pixels). */
	private static final float FOLDED = 11.0F, STRAIGHT = 12.0F;
	/** A pose that has a foot this far off the ground lifts it (pixels). */
	private static final float LIFTED = 0.8F;
	/** Half a leg, half its thickness, and how far a sole's edge, or the sole, may be under before the knee gives (pixels). */
	private static final float HALF = 6.0F, SOLE = 2.0F, EDGE = 0.3F, UNDER = 0.2F;
	/** The hip of a straight leg never goes up further than this for a foot that's lifted, and about half of it for a step (pixels). */
	private static final float GIVES = 1.8F;
	/** How much of its lift a stiff leg keeps in a crouch. */
	private static final float SHUFFLES = 0.3F;
	/** How fast a foot that its pose steps with leaves where it was kept for where the pose has it (shares a tick). */
	private static final float STEPS = 0.5F;
	/** Further than this it isn't the same place any more: carried off, not stood (pixels); not seen for this long (ticks), a body starts afresh. */
	private static final float AWAY = 16.0F, LOST = 3.0F;

	/** A body: where each foot is put down (the world, blocks), the step it's taking, and when it was last seen. */
	static final class Track {
		private final double[] x = new double[2], z = new double[2], fromX = new double[2], fromZ = new double[2], toX = new double[2], toZ = new double[2];
		private final float[] step = {-1.0F, -1.0F};
		private float seen = Float.NaN;
		private boolean anew;
		private final float[] more = new float[2];
		/** How each leg was last turned out of its pose, and how much of that is left since its foot was let go (1 to 0). */
		private final Quaternionf[] round = {new Quaternionf(), new Quaternionf()};
		private final float[] left = new float[2];
		/** Where each foot was wanted last. */
		private final double[] wantX = new double[2], wantZ = new double[2];
		private final boolean[] held = new boolean[2];
		/** Whether its pose was stepping with it. */
		private final boolean[] steps = new boolean[2];

		/** Whether a foot is away from where its pose has it. */
		boolean holds() {
			return this.held[0] || this.held[1];
		}

		/** Nothing is asked of it: the next frame that does starts afresh. */
		void leave() {
			this.seen = Float.NaN;
			this.held[0] = this.held[1] = this.steps[0] = this.steps[1] = false;
			this.left[0] = this.left[1] = this.more[0] = this.more[1] = 0.0F;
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
		// (and the frame it comes down in)
		boolean steps = stands && (up > 0.0F || track.steps[i]);
		track.steps[i] = up > 0.0F;
		if (steps) {
			double share = track.anew ? 0.0 : Math.max(0.0F, 1.0F - STEPS * passed);
			offX = (track.x[i] - track.wantX[i]) * share;
			offZ = (track.z[i] - track.wantZ[i]) * share;
			track.step[i] = -1.0F;
			rise = up;
		} else if (!stands || high - SOLE * leans(this.shin.set(turn).rotateX(bend)) > LIFTED) {
			// (the leg goes over into its pose as it's turned and folded: the foot itself may be swinging fast by now)
			track.step[i] = -1.0F;
			float left = track.anew ? 0.0F : Math.max(0.0F, track.left[i] - passed / LETS), share = track.left[i] <= 0.0F ? 0.0F : left / track.left[i];
			track.left[i] = left;
			track.more[i] *= share;
			this.fold[i] = bend;
			if (left <= 0.0F) {
				track.round[i].identity();
				track.x[i] = x;
				track.z[i] = z;
				return track.held[i] = false;
			}
			this.fold[i] += track.more[i];
			this.shin.identity().slerp(track.round[i], share, track.round[i]);
			turn.premul(track.round[i]).normalize();
			sole(turn, this.fold[i], this.foot).add(at);
			place.transformPosition(this.to.set(this.foot).div(16.0F));
			track.x[i] = eyeX + this.to.x;
			track.z[i] = eyeZ + this.to.z;
			return track.held[i] = true;
		} else {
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
				rise = RISE * Mth.square(Mth.sin(Mth.PI * s));
				if (s >= 1.0F) {
					track.step[i] = -1.0F;
				}
			}
		}
		track.wantX[i] = x;
		track.wantZ[i] = z;
		track.x[i] = x + offX;
		track.z[i] = z + offZ;
		this.fold[i] = bend;
		float was = track.more[i];
		track.more[i] = 0.0F;
		track.held[i] = offX * offX + offZ * offZ >= 1.0E-8;
		if (!steps && !track.held[i] && high >= -UNDER && rise <= 0.0F && was == 0.0F) {
			track.left[i] = 0.0F;
			track.round[i].identity();
			return false;
		}
		this.shin.set(turn).conjugate();
		this.to.add((float) offX, 0.0F, (float) offZ);
		this.back.set(place).invert().transformPosition(this.to).mul(16.0F);
		float quick = (steps ? STRIDES : Mth.lerp(straight, BENDS, FOLDS)) * passed;
		if (!folds) {
			// (a stiff leg is lifted at the hip; crouched the chest is right over it, and it only shuffles)
			rise *= Mth.lerp(straight, SHUFFLES, 1.0F);
			at.y -= rise;
		} else if (!steps && rise > 0.0F) {
			// (and one that folds a little: it would fold very far for the least lift of its foot; one that's folded has the trunk close over it)
			at.y -= rise * GIVES / (rise + GIVES) * straight;
		}
		float y = (steps ? floor : Math.min(this.foot.y, floor + UNDER)) - rise;
		this.to.y = y;
		for (int n = 0; n < 3; n++) {
			this.is.set(this.to).sub(at);
			float far = this.is.length(), knee = bend;
			if (folds) {
				knee = far >= 2.0F * HALF ? 0.0F : 2.0F * (float) Math.acos(far / (2.0F * HALF));
				if (!track.anew) {
					// (a straight leg folds far for the least lift of its foot)
					knee = bend + Mth.clamp(knee - bend, was - quick, was + quick);
				}
			}
			this.fold[i] = knee;
			// (the sole's edge is lower than its middle on a shin that leans)
			sole(turn, knee, this.foot);
			Quaternionf round = this.onto.rotationTo(this.foot, this.is);
			if (n == 2 || !folds) {
				track.more[i] = knee - bend;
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
