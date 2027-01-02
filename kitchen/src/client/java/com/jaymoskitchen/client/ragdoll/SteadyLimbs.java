package com.jaymoskitchen.client.ragdoll;

import com.jaymoskitchen.ragdoll.RagdollRig;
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
	private static final int[] ROOTS = {RagdollRig.NECK, RagdollRig.R_SHOULDER, RagdollRig.L_SHOULDER, RagdollRig.R_HIP, RagdollRig.L_HIP};
	private static final int[] TIPS = {RagdollRig.HEAD, RagdollRig.R_HAND, RagdollRig.L_HAND, RagdollRig.R_FOOT, RagdollRig.L_FOOT};

	private final RagdollRig rig;
	/** The points a tick ago and now (x, y, z each). */
	final double[] before, now;
	/** Each limb's way in the trunk's own frame, and how far it turned in the last tick. */
	private final Vector3f[] ways = new Vector3f[TIPS.length];
	private final float[] turned = new float[TIPS.length];
	private final float[] x, y, z, frame = new float[9];

	SteadyLimbs(RagdollRig rig) {
		this.rig = rig;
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
		if (rig.shape == RagdollRig.Shape.HUMANOID) {
			for (int i = 0; i < rig.count; i++) {
				x[i] = (float) (points[i * 3] - points[0]);
				y[i] = (float) (points[i * 3 + 1] - points[1]);
				z[i] = (float) (points[i * 3 + 2] - points[2]);
			}
			RagdollRig.frame(x, y, z, frame);
			for (int l = 0; l < TIPS.length; l++) {
				limb(l, afresh);
			}
		}
		if (afresh) {
			System.arraycopy(now, 0, before, 0, now.length);
		}
	}

	private void limb(int l, boolean afresh) {
		int root = ROOTS[l], tip = TIPS[l];
		float dx = x[tip] - x[root], dy = y[tip] - y[root], dz = z[tip] - z[root];
		float length = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (length < 1.0E-4F) {
			return;
		}
		Vector3f way = new Vector3f(frame[0] * dx + frame[1] * dy + frame[2] * dz, frame[3] * dx + frame[4] * dy + frame[5] * dz,
			frame[6] * dx + frame[7] * dy + frame[8] * dz).div(length);
		Vector3f was = ways[l];
		if (afresh || was == null) {
			ways[l] = way;
			turned[l] = 0.0F;
			return;
		}
		float turns = was.angle(way), most = Math.min(MOST, STARTS + turned[l]);
		if (turns > most) {
			way = new Quaternionf().slerp(new Quaternionf().rotationTo(was, way), most / turns).transform(new Vector3f(was)).normalize();
			turns = most;
			int o = tip * 3;
			now[o] = now[root * 3] + length * (frame[0] * way.x + frame[3] * way.y + frame[6] * way.z);
			now[o + 1] = now[root * 3 + 1] + length * (frame[1] * way.x + frame[4] * way.y + frame[7] * way.z);
			now[o + 2] = now[root * 3 + 2] + length * (frame[2] * way.x + frame[5] * way.y + frame[8] * way.z);
		}
		ways[l] = way;
		turned[l] = turns;
	}

	/** How far each limb was set right ({@link #right}), and when that was (ticks). */
	private final Quaternionf[] rights = new Quaternionf[TIPS.length], seen = new Quaternionf[TIPS.length];
	private double when;
	/** That changes by no more than this in a tick (radians); after this long (ticks) it starts afresh. */
	private static final float RIGHTS = 0.26F, WHOLE = 0.45F;
	private static final double AFRESH = 5.0;

	/**
	 * What sets limbs right as they're drawn (out of the ground and the body: {@code rights}, a turn to put before each one's own)
	 * brought as near to that as it comes by {@code time} (ticks) from what it was the last time. {@code own}: each one's own turn,
	 * which with that is no further than {@link #WHOLE} a tick from the last one either.
	 */
	void right(Quaternionf[] rights, Quaternionf[] own, double time) {
		float passed = (float) (time - when);
		for (int l = 0; l < rights.length; l++) {
			if (this.rights[l] == null || passed > AFRESH || passed < -AFRESH) {
				this.rights[l] = new Quaternionf(rights[l]);
				this.seen[l] = new Quaternionf(rights[l]).mul(own[l]);
				continue;
			}
			near(this.rights[l], rights[l], RIGHTS * Math.max(0.0F, passed));
			near(this.seen[l], rights[l].mul(own[l], new Quaternionf()), WHOLE * Math.max(0.0F, passed));
			this.rights[l].set(this.seen[l]).mul(new Quaternionf(own[l]).conjugate());
			rights[l].set(this.rights[l]);
		}
		if (passed > 0.0F || passed < -AFRESH) {
			when = time;
		}
	}

	/** The arms of a body getting up ({@link RisePose}), when each was last seen, and how far one goes in a tick (radians). */
	private final Quaternionf[] arms = new Quaternionf[TIPS.length];
	private final double[] risen = new double[TIPS.length];
	private static final float ARMS = 0.9F;

	/** Arm {@code l} (1 the right, 2 the left) of a body getting up, to be turned {@code turn} at {@code time}: brought as near to that as it comes. */
	void arm(int l, Quaternionf turn, double time) {
		float passed = (float) (time - risen[l]);
		if (arms[l] == null || passed > AFRESH || passed < -AFRESH) {
			arms[l] = new Quaternionf(turn);
			risen[l] = time;
			return;
		}
		near(arms[l], turn, ARMS * Math.max(0.0F, passed));
		risen[l] = Math.max(risen[l], time);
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
		double[] out = new double[now.length];
		for (int i = 0; i < out.length; i++) {
			out[i] = before[i] + (now[i] - before[i]) * partialTicks;
		}
		return out;
	}
}
