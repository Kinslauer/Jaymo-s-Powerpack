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

	/** Both forearms crossed in front of the view, depth-separated so they read clearly at every guard height. */
	private static void fists(GuardStance stance, float[] pose) {
		float lift = switch (stance) {
			case HIGH -> 28.0F;
			case LOW -> 10.0F;
			default -> 19.0F;
		};
		pose[BodyClips.TWIST] = 0.0F;
		pose[BodyClips.LEAN] = stance == GuardStance.HIGH ? 4.0F : stance == GuardStance.LOW ? 0.0F : 2.0F;
		pose[BodyClips.BANK] = 0.0F;
		pose[BodyClips.REACH_YAW] = -60.0F;
		pose[BodyClips.REACH_LIFT] = lift;
		pose[BodyClips.REACH] = 8.4F;
		pose[BodyClips.OFF_YAW] = -60.0F;
		pose[BodyClips.OFF_LIFT] = lift + 4.0F;
		pose[BodyClips.OFF_REACH] = 7.8F;
		pose[BodyClips.ELBOWS] = 0.5F;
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
