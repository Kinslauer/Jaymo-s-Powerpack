package com.jaymospowers.fight;

import com.jaymospowers.fight.anim.BodyClips.Motion;

/**
 * A blow on the new core: its body clip, how long it runs, when its blade is live, and what follows it. The greatsword's
 * two strokes come from Cleave's greatsword (DH1120's Cleave, MIT): the same ticks the clips were made for.
 */
public enum Move {
	/** The greatsword's first stroke, right to left. */
	GREATSWORD_FIRST(Motion.ATTACK_01, Motion.RECOVERY_01, 28, 16, 23, 1.0F, -70.0F, 1.4F),
	/** And its answer, left to right, a little heavier. */
	GREATSWORD_SECOND(Motion.ATTACK_02, Motion.RECOVERY_02, 28, 17, 23, 1.2F, 70.0F, 1.2F);

	/** The blade is live from this many ticks before the blow's peak to this many after (Cleave's swing window). */
	static final int LIVE_BEFORE = 4, LIVE_AFTER = 2;

	public final Motion clip, recoveryClip;
	public final int duration, peak, recovery;
	public final float damage, knockbackAngle, knockback;

	Move(Motion clip, Motion recoveryClip, int duration, int peak, int recovery, float damage, float knockbackAngle, float knockback) {
		this.clip = clip;
		this.recoveryClip = recoveryClip;
		this.duration = duration;
		this.peak = peak;
		this.recovery = recovery;
		this.damage = damage;
		this.knockbackAngle = knockbackAngle;
		this.knockback = knockback;
	}

	public int liveFrom() {
		return Math.max(0, this.peak - LIVE_BEFORE);
	}

	public int liveTo() {
		return Math.min(this.duration - 1, this.peak + LIVE_AFTER);
	}

	public boolean live(int elapsed) {
		return elapsed >= liveFrom() && elapsed <= liveTo();
	}
}
