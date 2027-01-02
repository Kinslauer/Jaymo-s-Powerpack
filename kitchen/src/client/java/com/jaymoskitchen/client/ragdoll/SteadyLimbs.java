package com.jaymoskitchen.client.ragdoll;

import com.jaymoskitchen.ragdoll.MeasuredRig;
import com.jaymoskitchen.ragdoll.RagdollRig;
import org.jspecify.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * A ragdoll's points as they're drawn: on the tick a body strikes the ground its physics can throw the head, an arm or a leg
 * to another side of the trunk all at once, which looks like a broken film. Here each of them turns against the trunk no
 * faster than it could have got going since the tick before ({@link #STARTS}), so it catches up with a hard
 * knock over two or three ticks. A limb that swings along is where the physics has it.
 */
final class SteadyLimbs {
	/** From standing still against the trunk a limb turns this far in a tick (radians), and as far as in the last one on top, but never further than {@code MOST}. */
	private static final float STARTS = 0.22F, MOST = 0.42F;
	private static final int[] BEAST_ROOTS = {RagdollRig.SNOUT, RagdollRig.FRONT_RIGHT, RagdollRig.FRONT_LEFT, RagdollRig.BACK_RIGHT, RagdollRig.BACK_LEFT};
	private static final int[] BEAST_TIPS = {RagdollRig.MUZZLE, RagdollRig.FR_FOOT, RagdollRig.FL_FOOT, RagdollRig.BR_FOOT, RagdollRig.BL_FOOT};
	private static final int[] ROOTS = {RagdollRig.NECK, RagdollRig.R_SHOULDER, RagdollRig.L_SHOULDER, RagdollRig.R_HIP, RagdollRig.L_HIP};
	private static final int[] TIPS = {RagdollRig.HEAD, RagdollRig.R_HAND, RagdollRig.L_HAND, RagdollRig.R_FOOT, RagdollRig.L_FOOT};

	private final RagdollRig rig;
	/** The points a tick ago and now (x, y, z each). */
	final double[] before, now;
	/** Each limb's way in the trunk's own frame, and how far it turned in the last tick. */
	private final Vector3f[] ways = new Vector3f[TIPS.length];
	private final float[] turned = new float[TIPS.length];
	private final float[] x, y, z, frame = new float[9];
	/** Its arms' way out of the fold, and back into it. */
	final Tuck tuck = new Tuck();
	/** A trunk this much of its body's height from its middle to its side, and at least so much broader than deep, is a broad one. */
	private static final float BROAD = 0.195F, FLATTER = 1.2F;
	/** Whether it's a golem's or a warden's sort of build: up on its side it would stand on its shoulder ({@link RisePose#sits}). */
	final boolean broad;
	/** The middle of a measured person's trunk as it stands, and half its size (x, y, z, blocks); null for any other. */
	final float @Nullable [] trunk;
	/** How high a person's hips are as it stands (blocks). */
	final float hips;
	/** How low the physics' own points come. */
	private double lowest;

	SteadyLimbs(RagdollRig rig) {
		this.rig = rig;
		boolean person = rig.shape == RagdollRig.Shape.HUMANOID;
		MeasuredRig built = person ? MeasuredRig.get(rig.measure) : null;
		this.broad = built != null ? built.trunk.hx() > BROAD * built.height && built.trunk.hx() > FLATTER * built.trunk.hz()
			: person && rig.restX[RagdollRig.L_SHOULDER] > BROAD * rig.height;
		this.hips = person ? rig.restY[RagdollRig.R_HIP] : 0.0F;
		float size = built == null ? 0.0F : rig.height / built.height;
		this.trunk = built == null ? null : new float[] {built.trunk.cx() * size, built.trunk.cy() * size, built.trunk.cz() * size,
			built.trunk.hx() * size, built.trunk.hy() * size, built.trunk.hz() * size};
		this.before = new double[rig.count * 3];
		this.now = new double[rig.count * 3];
		this.x = new float[rig.count];
		this.y = new float[rig.count];
		this.z = new float[rig.count];
	}

	/** The physics' points of a tick; {@code afresh}: the first, or the first again after a while. */
	void take(double[] points, boolean afresh) {
		if (!afresh) {
			System.arraycopy(now, 0, before, 0, now.length);
		}
		System.arraycopy(points, 0, now, 0, now.length);
		if (rig.shape == RagdollRig.Shape.HUMANOID || rig.shape == RagdollRig.Shape.QUADRUPED) {
			for (int i = 0; i < rig.count; i++) {
				x[i] = (float) (points[i * 3] - points[0]);
				y[i] = (float) (points[i * 3 + 1] - points[1]);
				z[i] = (float) (points[i * 3 + 2] - points[2]);
			}
			RagdollRig.frame(x, y, z, frame);
			lowest = Double.MAX_VALUE;
			for (int i = 0; i < rig.count; i++) {
				lowest = Math.min(lowest, points[i * 3 + 1] - rig.radius[i]);
			}
			for (int l = 0; l < TIPS.length; l++) {
				limb(l, afresh);
			}
		}
		if (afresh) {
			System.arraycopy(now, 0, before, 0, now.length);
		}
	}

	private void limb(int l, boolean afresh) {
		boolean beast = rig.shape == RagdollRig.Shape.QUADRUPED;
		int root = (beast ? BEAST_ROOTS : ROOTS)[l], tip = (beast ? BEAST_TIPS : TIPS)[l];
		float dx = x[tip] - x[root], dy = y[tip] - y[root], dz = z[tip] - z[root];
		float length = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (length < 1.0E-4F) {
			return;
		}
		Vector3f way = Scratch.vec(frame[0] * dx + frame[1] * dy + frame[2] * dz, frame[3] * dx + frame[4] * dy + frame[5] * dz,
			frame[6] * dx + frame[7] * dy + frame[8] * dz).div(length);
		Vector3f was = ways[l];
		if (afresh || was == null) {
			ways[l] = new Vector3f(way);
			turned[l] = 0.0F;
			return;
		}
		float turns = was.angle(way), most = Math.min(MOST, STARTS + turned[l]);
		if (turns > most) {
			way = Scratch.turn().slerp(Scratch.turn().rotationTo(was, way), most / turns).transform(Scratch.vec(was)).normalize();
			turns = most;
			int o = tip * 3;
			now[o] = now[root * 3] + length * (frame[0] * way.x + frame[3] * way.y + frame[6] * way.z);
			now[o + 1] = now[root * 3 + 1] + length * (frame[1] * way.x + frame[4] * way.y + frame[7] * way.z);
			now[o + 2] = now[root * 3 + 2] + length * (frame[2] * way.x + frame[5] * way.y + frame[8] * way.z);
			// (left behind by a body that strikes the ground, it isn't left in the ground)
			now[o + 1] = Math.max(now[o + 1], lowest + rig.radius[tip]);
		}
		was.set(way);
		turned[l] = turns;
	}

	/** How far each limb was set right ({@link #right}), and when that was (ticks). */
	private final Quaternionf[] rights = new Quaternionf[TIPS.length], seen = new Quaternionf[TIPS.length];
	private double when;
	/** That changes by no more than this in a tick (radians); after this long (ticks) it starts afresh. */
	private static final float RIGHTS = 0.26F, WHOLE = 0.45F;
	private static final double AFRESH = 5.0;
	/** The head gets to that speed bit by bit: no more than this faster than in the tick before (radians a tick). */
	private static final float NODS = 0.16F;
	private float nods;

	/**
	 * What sets limbs right as they're drawn (out of the ground and the body: {@code rights}, a turn to put before each one's own)
	 * brought as near to that as it comes by {@code time} (ticks) from what it was the last time. {@code own}: each one's own turn,
	 * which with that is no further than {@link #WHOLE} a tick from the last one either. {@code stands}: it's still
	 * upright as it goes limp, so its head was straight till now, and nods from there.
	 */
	void right(Quaternionf[] rights, Quaternionf[] own, double time, boolean stands) {
		float passed = (float) (time - when);
		for (int l = 0; l < rights.length; l++) {
			if (this.rights[l] == null || passed > AFRESH || passed < -AFRESH) {
				if (stands && l == 0) {
					Quaternionf nod = Scratch.turn(rights[0]).mul(own[0]);
					near(Scratch.turn(), nod, NODS);
					rights[0].set(nod).mul(Scratch.turn(own[0]).conjugate());
				}
				this.rights[l] = new Quaternionf(rights[l]);
				this.seen[l] = new Quaternionf(rights[l]).mul(own[l]);
				nods = l == 0 ? 0.0F : nods;
				continue;
			}
			near(this.rights[l], rights[l], RIGHTS * Math.max(0.0F, passed));
			Quaternionf was = l == 0 ? Scratch.turn(this.seen[0]) : null;
			near(this.seen[l], rights[l].mul(own[l], Scratch.turn()), (l == 0 ? Math.min(WHOLE, NODS + nods) : WHOLE) * Math.max(0.0F, passed));
			if (was != null && passed > 0.01F) {
				nods = 2.0F * (float) Math.acos(Math.min(1.0F, Math.abs(was.dot(this.seen[0])))) / passed;
			}
			this.rights[l].set(this.seen[l]).mul(Scratch.turn(own[l]).conjugate());
			rights[l].set(this.rights[l]);
		}
		if (passed > 0.0F || passed < -AFRESH) {
			when = time;
		}
	}

	/** How a body lay when its limbs were last set right, since when it has lain so, and how that left them and how far up it. */
	private float @Nullable [] lay;
	private double lain, looked;
	private boolean answered;
	final Quaternionf[] answer = {new Quaternionf(), new Quaternionf(), new Quaternionf(), new Quaternionf(), new Quaternionf()};
	float lifted;
	final float[] outs = new float[4];
	/** Lying within this (blocks, radians) of how it did for so long (ticks), it lies still: nothing of it is looked at again until it moves. */
	private static final float LIES = 1.5E-3F;
	private static final double RESTS = 20.0;

	/** Whether {@link #answer} still holds for a body lying as {@code lies} says at {@code time}: it lies still, or this is another look at the same frame. */
	boolean still(float[] lies, double time) {
		boolean same = lay != null && lay.length == lies.length && time >= looked && time - looked < AFRESH;
		for (int i = 0; same && i < lies.length; i++) {
			same = Math.abs(lay[i] - lies[i]) < LIES;
		}
		if (!same) {
			if (lay == null || lay.length != lies.length) {
				lay = new float[lies.length];
			}
			System.arraycopy(lies, 0, lay, 0, lies.length);
			lain = time;
			answered = false;
		}
		boolean rests = time - lain > RESTS;
		if (!answered || !rests && time != looked) {
			looked = time;
			return false;
		}
		looked = time;
		if (rests) {
			// (what it was set right by goes on from here when it's moved)
			when = propped = time;
			for (Seen seen : beast) {
				seen.stays(time);
			}
		}
		return true;
	}

	/** Whether it has lain still for long. */
	boolean rested() {
		return looked - lain > RESTS;
	}

	/** It was left so. */
	void answers(int l, Quaternionf turn) {
		answer[l].set(turn);
		answered = true;
	}

	/** A beast's head and legs ({@link Sprawl}). */
	final Seen[] beast = {new Seen(), new Seen(), new Seen(), new Seen(), new Seen()};

	/**
	 * A part of a beast that's set right as it's drawn (a limb, a tail). One that swings into the ground or the trunk stays there while
	 * its physics goes on, so what counts is how fast it's seen to turn.
	 */
	static final class Seen {
		private static final float STARTS = 0.24F, MOST = 0.5F;
		/** So much of what it was set right by is given back in a tick before it's looked at again: it stays on the side it went out of something by. */
		private static final float GIVES = 0.2F;
		private @Nullable Quaternionf right, seen;
		private float goes;
		private double when;

		/** Whether it was drawn at {@code time} already. */
		boolean drawn(double time) {
			return seen != null && when == time;
		}

		boolean known() {
			return seen != null;
		}

		/** It's drawn at {@code time} as it was the last time. */
		void stays(double time) {
			if (seen != null) {
				when = time;
				goes = 0.0F;
			}
		}

		/** How it was drawn the last time. */
		Quaternionf last() {
			return Scratch.turn(seen);
		}

		private boolean afresh(double time) {
			return seen == null || Math.abs(time - when) > AFRESH;
		}

		/** What it's set right from at {@code time}, {@code own} being its own turn. */
		Quaternionf from(Quaternionf own, double time) {
			return afresh(time) ? Scratch.turn(own) : Scratch.turn().slerp(right, (float) Math.pow(1.0F - GIVES, Math.max(0.0, time - when))).mul(own);
		}

		/** Brings {@code turn}, what it should be turned at {@code time}, as near to that as it comes. */
		Quaternionf to(Quaternionf turn, Quaternionf own, double time) {
			float passed = (float) (time - when);
			if (afresh(time)) {
				goes = 0.0F;
				seen = seen == null ? new Quaternionf(turn) : seen.set(turn);
			} else {
				Quaternionf was = Scratch.turn(seen);
				near(seen, turn, Math.min(MOST, STARTS + goes) * Math.max(0.0F, passed));
				if (passed > 0.01F) {
					goes = 2.0F * (float) Math.acos(Math.min(1.0F, Math.abs(was.dot(seen)))) / passed;
				}
			}
			right = (right == null ? new Quaternionf() : right).set(seen).mul(Scratch.turn(own).conjugate());
			when = time;
			return turn.set(seen);
		}
	}

	private float props;
	private double propped;
	/** What a beast is held up by its legs changes by no more than this in a tick (pixels). */
	private static final float LIFTS = 1.0F;

	/** How far a beast is held up at {@code time}, when it should be {@code most}. */
	float props(float most, double time) {
		float passed = (float) (time - propped), step = LIFTS * Math.max(0.0F, passed);
		props = Math.abs(passed) > AFRESH ? most : Math.max(props - step, Math.min(props + step, most));
		propped = time;
		return props;
	}

	/** The knees and hocks of a beast getting up ({@link BeastRise}): how they were folded, how fast that went, and when; and its head and legs. */
	private final float[] folds = new float[4], folding = new float[4];
	private final double[] folded = new double[4];
	final Seen rises = new Seen();
	final Seen[] stands = {new Seen(), new Seen(), new Seen(), new Seen()};

	/** The fold of leg {@code i} at {@code time}, to be {@code fold} (radians): as near to that as it comes, opening no faster than {@code opens} a tick. */
	float fold(int i, float fold, float opens, double time) {
		float passed = (float) (time - folded[i]);
		folded[i] = time;
		if (Math.abs(passed) > AFRESH) {
			folding[i] = 0.0F;
			return folds[i] = fold;
		}
		if (passed <= 0.0F) {
			return folds[i];
		}
		// (one going the other way has to stop first)
		float way = Math.max(0.0F, folding[i] * Math.signum(fold - folds[i]));
		float most = Math.min(Seen.MOST, Seen.STARTS + way) * passed, goes = Math.max(-most, Math.min(most, fold - folds[i]));
		if (goes * folds[i] < 0.0F) {
			goes = Math.copySign(Math.min(Math.abs(goes), opens * passed), goes);
		}
		folding[i] = goes / passed;
		return folds[i] += goes;
	}

	private long rose = Long.MIN_VALUE;
	private float up;

	/**
	 * Which side of a beast is up (1 its right, -1 its left) in the rise that began at {@code start}: {@code lies}, how far up (the
	 * sine) its right was as it was drawn lying, if that says it, or as the rise was told ({@code told}). The same to its end.
	 */
	float side(long start, float lies, float told) {
		if (rose != start) {
			rose = start;
			up = Math.abs(lies) > 0.2F ? Math.signum(lies) : told;
		}
		return up;
	}

	/** The arms of a body getting up ({@link RisePose}), when each was last seen, and how far one goes in a tick (radians). */
	private final Quaternionf[] arms = new Quaternionf[TIPS.length];
	private final double[] risen = new double[TIPS.length];
	/** Where each was the time before, and how far it could go since (radians; 0: anywhere). */
	private final Quaternionf[] were = new Quaternionf[TIPS.length];
	private final float[] could = new float[TIPS.length];
	private static final float ARMS = 0.69F;

	/** Arm {@code l} (1 the right, 2 the left) of a body getting up, to be turned {@code turn} at {@code time}: brought as near to that as it comes. */
	void arm(int l, Quaternionf turn, double time) {
		float passed = (float) (time - risen[l]);
		if (arms[l] == null || passed > AFRESH || passed < -AFRESH) {
			arms[l] = new Quaternionf(turn);
			were[l] = new Quaternionf(turn);
			could[l] = 0.0F;
			risen[l] = time;
			return;
		}
		if (passed > 0.0F) {
			were[l].set(arms[l]);
			could[l] = ARMS * passed;
		}
		near(arms[l], turn, ARMS * Math.max(0.0F, passed));
		risen[l] = Math.max(risen[l], time);
	}

	/** That arm, turned a little on from there to {@code turn} (out of what it met on its way): no further in all than it could go. */
	void onward(int l, Quaternionf turn) {
		if (could[l] > 0.0F) {
			arms[l].set(were[l]);
			near(arms[l], turn, could[l]);
		} else {
			turn.set(arms[l]);
		}
	}

	/** {@code was} turned toward {@code to}, by {@code most} (radians) at the most; {@code to} is that then too. */
	private static void near(Quaternionf was, Quaternionf to, float most) {
		float turns = 2.0F * (float) Math.acos(Math.min(1.0F, Math.abs(was.dot(to))));
		if (turns > most) {
			was.slerp(to, most / turns);
			to.set(was);
		} else {
			was.set(to);
		}
	}

	/** Every point between the last two ticks: x, y, z each. */
	double[] points(float partialTicks) {
		return points(partialTicks, new double[now.length]);
	}

	/** As above, into {@code out}. */
	double[] points(float partialTicks, double[] out) {
		for (int i = 0; i < out.length; i++) {
			out[i] = before[i] + (now[i] - before[i]) * partialTicks;
		}
		return out;
	}
}
