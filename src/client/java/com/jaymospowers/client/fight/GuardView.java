package com.jaymospowers.client.fight;

import com.jaymospowers.fight.GuardStance;
import com.jaymospowers.fight.anim.BodyClips;
import com.jaymospowers.fight.anim.BodyRig.Grip;

/**
 * Where your own guard is drawn in first person: the same five guards as everyone else sees ({@link GuardStance#pose}),
 * moved to where your eyes would have them, so that each shows which it is and none stands before what you're fighting. The
 * high guard lies along the top of the view, the hanging guard comes down its side, the low guard lies along the bottom.
 */
final class GuardView {
	private GuardView() {
	}

	/** Turns {@code pose}, {@code stance}'s as others see it, into your own view's. */
	static void place(GuardStance stance, Grip grip, float[] pose) {
		if (grip == Grip.FISTS) {
			fists(stance, pose);
			return;
		}
		boolean both = grip.both(), haft = grip == Grip.HAFT;
		switch (stance) {
			case HIGH -> at(pose, both ? 12 : -4, haft ? 39 : both ? 46 : 41, both ? 15.5F : 15, -86, both ? 3 : 5);
			case HANGING -> at(pose, both ? 46 : 28, 40, both ? 15.5F : 14.5F, both ? -34 : -26, -36);
			case LOW -> at(pose, both ? 14 : 4, both ? -36 : -25, both ? 10.5F : 12, both ? -46 : -52, both ? -4 : 2);
			case MIDDLE -> pose[BodyClips.REACH_LIFT] += grip == Grip.ONE ? 5 : 0;
			case LONG -> {
			}
		}
	}

	/**
	 * Bare fists, each boxing style's guard with the middle of the view left open. The high one (the Arrow Slit) stands a
	 * forearm up on either side of what you look at, with a narrow slot between to see through; the middle one (the Long Guard)
	 * holds the off hand out ahead, under the aim; the low one (the Bastion) lays the main forearm along the bottom.
	 */
	private static void fists(GuardStance stance, float[] pose) {
		pose[BodyClips.TWIST] = 0.0F;
		pose[BodyClips.BANK] = 0.0F;
		pose[BodyClips.ELBOWS] = 0.5F;
		switch (stance) {
			case HIGH -> fists(pose, 9, -14, 33, 9.5F, -14, 33, 9.5F);
			case LOW -> fists(pose, -2, -60, -10, 8, -49, 6, 5.6F);
			default -> fists(pose, -4, -49, 6, 5.6F, -4, -8, 9);
		}
	}

	private static void fists(float[] pose, float lean, float yaw, float lift, float reach, float offYaw, float offLift, float offReach) {
		pose[BodyClips.LEAN] = lean;
		pose[BodyClips.REACH_YAW] = yaw;
		pose[BodyClips.REACH_LIFT] = lift;
		pose[BodyClips.REACH] = reach;
		pose[BodyClips.OFF_YAW] = offYaw;
		pose[BodyClips.OFF_LIFT] = offLift;
		pose[BodyClips.OFF_REACH] = offReach;
	}

	/** Whether the arms would only be in the way: both raised before your eyes. */
	static boolean armless(GuardStance stance, Grip grip) {
		return grip.both() && (stance == GuardStance.HIGH || stance == GuardStance.HANGING);
	}

	private static void at(float[] pose, float reachYaw, float reachLift, float reach, float bladeYaw, float bladeLift) {
		pose[BodyClips.REACH_YAW] = reachYaw;
		pose[BodyClips.REACH_LIFT] = reachLift;
		pose[BodyClips.REACH] = reach;
		pose[BodyClips.BLADE_YAW] = bladeYaw;
		pose[BodyClips.BLADE_LIFT] = bladeLift;
	}
}
