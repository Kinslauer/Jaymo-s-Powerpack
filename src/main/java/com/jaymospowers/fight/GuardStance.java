package com.jaymospowers.fight;

import static com.jaymospowers.fight.anim.BodyClips.*;

import com.jaymospowers.fight.anim.BodyClips;
import com.jaymospowers.fight.anim.BodyClips.Clip;
import com.jaymospowers.fight.anim.BodyClips.Motion;
import com.jaymospowers.fight.anim.BodyRig.Grip;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

/**
 * The five guards (Andy, 2026-12-25: "our high mid and low guard, and hanging and long guards should be adapted too. those
 * are key to our defense and combat identity"), each a pose in {@link BodyClips}' channels for each way a weapon is held.
 * The pose is what guards: the server lays it on the body and a blow is stopped only where it meets the weapon
 * ({@link Guard}), so the high guard keeps the head, the middle the trunk, the low the legs, the hanging guard the head and
 * the weapon side behind a point hung down, and the long guard only what comes straight along it, held far out. Bare arms
 * hold the three lines, each a boxer's guard (Andy, 2026-12-18), whether the style is learnt or not: the forearms are what guards.
 */
public enum GuardStance {
	// The wheel's order, low to high. Channels: twist, lean, reach yaw, reach lift, reach, blade yaw, blade lift, roll, stride, brace, bank, head yaw, head pitch
	LONG(null,
		pose(-14, 9, -13, -10, 12, 1, 9, 60, 15, 0, 0, 0, 3),
		pose(-6, 9, 3, -16, 10.5F, 0, 13, 60, 14, 0, 0, 0, 3),
		pose(-10, 9, 3, -20, 9, 0, 14, 60, 15, 0, 0, 0, 3)),
	// (bare arms: twist, lean, main fist yaw, lift and reach, off fist yaw, lift and reach, stride, elbows, bank, head yaw, head pitch)
	/** Bare arms: the Bastion, side on behind the main shoulder, that forearm across the belly and the off fist under the chin: the head is what it leaves. */
	LOW(pose(-34, 2, -52, -50, 7.6F, -24, 3, 5.2F, -10, 0.75F, 2, 8, 6),
		pose(6, 10, -6, -60, 10.5F, -52, -34, 60, 12, 0, -2, 0, 6),
		pose(10, 10, 16, -56, 9.5F, -58, -30, 60, 12, 0, -2, 0, 6),
		pose(10, 10, 4, -56, 9, -58, -34, 60, 12, 0, -2, 0, 6)),
	/** Bare arms: the Long Guard, both arms out ahead, the hands together. */
	MIDDLE(pose(12, 5, -26, 2, 9.0F, -26, 4, 9.2F, 11, 0.5F, 0, 0, 5),
		pose(6, 7, -8, -40, 10.5F, -56, 50, 50, 11, 0, -1, 0, 4),
		// (Cleave's own guard: the flat of the blade laid across, the off hand braced along it)
		pose(5, 8, 3, -13, 7.5F, -82, 17, 78, 12, 1, -3, 0, 5),
		pose(8, 7, 2, -34, 8.5F, -68, 38, 50, 12, 0, -1, 0, 4)),
	/** Bare arms: the Arrow Slit, elbows in, both forearms up before the face, crouched in behind them. */
	HIGH(pose(0, 14, -26, 38, 6.4F, -26, 38, 6.4F, 9, 0.5F, 0, 0, -6),
		pose(4, 2, 4, 36, 10.5F, -84, 6, -60, 10, 0, 1, 0, 1),
		pose(5, 2, 6, 34, 9.5F, -86, 5, -60, 10, 1, 1, 0, 1),
		pose(5, 2, 2, 32, 9.5F, -86, 5, -60, 10, 0, 1, 0, 1)),
	HANGING(null,
		pose(10, 5, 4, 36, 10.5F, -44, -44, 130, 13, 0, 2, 0, 2),
		pose(12, 5, 26, 30, 9.5F, -58, -40, 130, 13, 0, 2, 0, 2),
		pose(12, 5, 14, 30, 9.5F, -52, -44, 130, 13, 0, 2, 0, 2));

	/** Ticks a guard takes to come up from rest, and to go from one stance to another. */
	public static final int RAISE = 3, STEP = 4;
	/** Ticks a guard bash runs, and when it lands (Cleave's). */
	public static final int BASH = 15, BASH_LANDS = 9;

	/** Bare fists behind a shield: the chin covered whatever the shield does (its arm is posed over this). */
	private static final float[] BEHIND_SHIELD = pose(6, 6, -26, 10, 5.6F, -20, 6, 6.6F, 9, 0.5F, 0, 0, 4);

	private final float @Nullable [] bare;
	private final float[] one, hilt, haft;

	GuardStance(float @Nullable [] bare, float[] one, float[] hilt, float[] haft) {
		this.bare = bare;
		this.one = one;
		this.hilt = hilt;
		this.haft = haft;
	}

	private static float[] pose(float... channels) {
		float[] pose = new float[CHANNELS];
		System.arraycopy(channels, 0, pose, 1, channels.length);
		return pose;
	}

	/** This guard's pose with a weapon held by {@code grip}, not to be written to. */
	public float[] pose(Grip grip) {
		return grip == Grip.FISTS ? this.bare == null ? MIDDLE.bare : this.bare : grip == Grip.ONE ? this.one : grip == Grip.HAFT ? this.haft : this.hilt;
	}

	/** A fighter's pose behind a raised shield with {@code grip} in the main hand, before the shield's arm is laid over it. */
	public float[] shieldPose(Grip grip) {
		return grip == Grip.FISTS ? BEHIND_SHIELD : pose(grip);
	}

	/** Whether {@code style} holds this guard: light weapons and swords all five, the rest the three lines (Andy, 2026-12-21). */
	public boolean fits(Style style) {
		return this != LONG && this != HANGING
			|| style == Style.SWORD || style == Style.DAGGER || style == Style.RAPIER || style == Style.GREATSWORD;
	}

	public String id() {
		return name().toLowerCase(Locale.ROOT);
	}

	/** Adds the guard bash's shove, {@code tick} ticks in, to {@code pose}: Cleave's clip, as what it changes from its own guard. */
	public static void bash(float tick, float[] pose, Grip grip) {
		Clip clip = Style.GREATSWORD.clips.get(Motion.GUARD_BASH);
		if (clip == null || tick < 0 || tick >= BASH) {
			return;
		}
		float[] now = new float[CHANNELS], rest = new float[CHANNELS];
		clip.sample(tick, now);
		clip.sample(0, rest);
		for (int i = 1; i < CHANNELS; i++) {
			if (grip == Grip.FISTS && i >= REACH_YAW && i <= BRACE && i != STRIDE) {
				continue; // (those channels are the fists' own)
			}
			pose[i] += now[i] - rest[i];
		}
		if (grip == Grip.FISTS) {
			// bare hands shove: drawn in, then both thrust out as it lands
			float push = tick < BASH_LANDS ? -2.5F * (float) Math.sin(Math.PI * tick / BASH_LANDS) + 2.5F * (float) Math.pow(tick / BASH_LANDS, 4)
				: 2.5F * (BASH - tick) / (BASH - BASH_LANDS);
			pose[REACH] += push;
			pose[OFF_REACH] += push;
		}
		pose[BRACE] = Math.clamp(pose[BRACE], 0.0F, 1.0F);
	}
}
