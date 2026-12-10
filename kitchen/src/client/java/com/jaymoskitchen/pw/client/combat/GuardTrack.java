package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.KMth;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

/**
 * How your own raised guard follows the camera in first person ({@code GuardFirstPersonMixin}; Andy, 2026-12-01: "the
 * blade to track within the camera for blocking"). Two parts, worked out each frame:
 * <ul>
 * <li><b>Where you look:</b> looking up lifts the blade and lays it flatter, to cover the head; looking down drops it
 * across the legs.</li>
 * <li><b>Where you turn:</b> the blade swings a little into the turn (sideways and up or down with it) and springs back
 * to the middle once you stop, so a quick look to the side brings the guard round with it.</li>
 * </ul>
 * Off with Reduced motion's camera kicks (MotionSettings) only for the swing into the turn; the look follows always.
 */
public final class GuardTrack {
	/** Looking this far up or down (degrees) is the whole of the look's follow: this far up and down the view, and this much flatter or steeper. */
	static final float LOOK_FULL = 70.0F, LOOK_RISE = 0.1F, LOOK_TILT = 25.0F;
	/** Turning: how much of a degree's turn carries into the blade (view units, and degrees of turn), the most it goes, and how fast it settles (a share a second). */
	static final float TURN_MOVE = 0.004F, TURN_ANGLE = 0.35F, TURN_MOST = 0.12F, TURN_ANGLE_MOST = 18.0F, SETTLE = 9.0F;

	/** (Guard stances) A high or low stance: how far up or down the view the guard sits, how much flatter or steeper, and how much of the look's follow it keeps. */
	static final float STANCE_RISE = 0.14F, STANCE_TILT = 22.0F, STANCE_LOOK = 0.3F;

	private static float lastYaw = Float.NaN, lastPitch, leadX, leadY;
	private static long lastNanos;

	private GuardTrack() {
	}

	/** The guard's extra offset this frame: x and y across the view, then extra yaw and pitch (degrees). */
	public static float[] offset(LocalPlayer player) {
		float partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true);
		float yaw = player.getViewYRot(partial), pitch = player.getViewXRot(partial);
		long now = System.nanoTime();
		float gap = lastNanos == 0L ? 1.0F : (now - lastNanos) / 1.0E9F;
		float dt = Math.min(0.1F, gap);
		lastNanos = now;
		if (Float.isNaN(lastYaw) || gap > 0.25F) {
			// the guard just came up (or the game stalled): start from where the eyes are
			lastYaw = yaw;
			lastPitch = pitch;
			leadX = 0.0F;
			leadY = 0.0F;
		}
		float dYaw = Mth.wrapDegrees(yaw - lastYaw), dPitch = pitch - lastPitch;
		lastYaw = yaw;
		lastPitch = pitch;
		if (com.jaymoskitchen.pw.client.MotionSettings.reduced()) {
			leadX = 0.0F;
			leadY = 0.0F;
		} else {
			// into the turn, then back to the middle
			leadX = KMth.clamp(leadX + dYaw, -TURN_ANGLE_MOST / TURN_ANGLE, TURN_ANGLE_MOST / TURN_ANGLE);
			leadY = KMth.clamp(leadY + dPitch, -TURN_ANGLE_MOST / TURN_ANGLE, TURN_ANGLE_MOST / TURN_ANGLE);
			float keep = (float) Math.exp(-SETTLE * dt);
			leadX *= keep;
			leadY *= keep;
		}
		float look = KMth.clamp(pitch / LOOK_FULL, -1.0F, 1.0F);
		int stance = com.jaymoskitchen.pw.combat.GuardStances.stance(player);
		float baseY = 0.0F, baseTilt = 0.0F;
		if (stance != com.jaymoskitchen.pw.combat.GuardStances.MID) {
			// (guard stances) held on its line: high up and laid flat over the head, low down and steep across the legs; the
			// look only tips it within that line (further along it, or a little back toward the middle)
			baseY = stance * STANCE_RISE;
			baseTilt = -stance * STANCE_TILT;
			look *= STANCE_LOOK;
		}
		float x = KMth.clamp(leadX * TURN_MOVE, -TURN_MOST, TURN_MOST);
		float y = baseY - look * LOOK_RISE - KMth.clamp(leadY * TURN_MOVE, -TURN_MOST, TURN_MOST);
		return new float[] {x, y, -leadX * TURN_ANGLE, baseTilt + look * LOOK_TILT - leadY * TURN_ANGLE};
	}
}
