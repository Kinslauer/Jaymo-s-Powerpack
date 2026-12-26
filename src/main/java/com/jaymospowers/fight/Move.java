package com.jaymospowers.fight;

import com.jaymospowers.fight.anim.BodyClips.Motion;

/**
 * A blow on the new core: its body clip and the recovery after it, how long each runs (ticks), when the blade lands, and
 * how hard. A {@link Style} strings its moves in order. {@code liveBefore} and {@code liveAfter} are the ticks round the
 * peak the blade cuts in; {@code knockbackAngle} turns the push from straight ahead (positive toward the main hand). {@code off}:
 * a punch of the off hand's.
 */
public record Move(int index, Motion clip, Motion recoveryClip, int duration, int peak, int recovery, int liveBefore, int liveAfter, float damage,
	float knockbackAngle, float knockback, boolean off) {

	public int liveFrom() {
		return Math.max(0, this.peak - this.liveBefore);
	}

	public int liveTo() {
		return Math.min(this.duration - 1, this.peak + this.liveAfter);
	}

	public boolean live(int elapsed) {
		return elapsed >= liveFrom() && elapsed <= liveTo();
	}
}
