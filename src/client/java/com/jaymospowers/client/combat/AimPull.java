package com.jaymospowers.client.combat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Andy (2026-12-20): "instead of the lockon dot the crosshair should magnetize to who you're fighting, only slightly so you
 * can still switch targets".
 * <p>
 * In combat mode the view is drawn a little toward the one you last struck at ({@link FightingClient#foe}), every frame,
 * as the mouse turns it ({@code FlickLookMixin}). Only while they're near the crosshair (within {@link #CONE} degrees),
 * within {@link #RANGE} blocks and in plain sight; not at all while the crosshair is on them already. It closes a share of
 * the gap a second ({@link #RATE}) and never turns faster than {@link #MAX_SPEED}, so a hand on the mouse always wins; and
 * once you turn away from them yourself it lets go for {@link #LET_GO_MS}, so another foe is easy to swing round to. Strike
 * at someone else and the pull is theirs.
 * <p>
 * Andy (2026-12-21): "the magnetism doesnt feel good, unless you are mid swing": it pulls only while a swing is under way
 * ({@link FightingClient#swinging}), and never while the lock-on holds someone (the lock turns the view itself).
 */
public final class AimPull {
	/** How far round from the crosshair the one you fight may be and still be pulled to (degrees), and how near (blocks). */
	static final double CONE = 15.0, RANGE = 8.0;
	/** The share of the gap closed a second (as 1 - e^-RATE), and the fastest it turns the view (degrees a second). */
	static final double RATE = 1.6, MAX_SPEED = 14.0;
	/** Turned away from them by hand faster than this (degrees a frame), the pull lets go this long (ms). */
	static final double HAND_AWAY = 0.4;
	static final long LET_GO_MS = 300L;
	/** {@code LocalPlayer#turn} takes its turn in these: degrees times this many. */
	private static final double TURN_UNIT = 0.15;

	/** When the last frame's pull was worked out (ns), the pitch part kept for the pitch's hook, and until when it lets go (ms). */
	private static long lastFrame;
	private static double pitchExtra;
	private static long letGoUntil;

	private AimPull() {
	}

	/** The mouse's yaw turn this frame ({@code turn} units), with the pull's added; works out the pitch's too. */
	public static double yaw(double yaw, double pitch) {
		long now = System.nanoTime();
		double dt = lastFrame == 0L ? 0.0 : Math.min((now - lastFrame) / 1.0E9, 0.05);
		lastFrame = now;
		pitchExtra = 0.0;
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (dt <= 0.0 || player == null || minecraft.level == null || minecraft.gui.screen() != null || !FightingClient.swinging()
			|| com.jaymospowers.client.LockOnClient.locked() != null) {
			return yaw;
		}
		int id = FightingClient.foe();
		if (id < 0 || !(minecraft.level.getEntity(id) instanceof LivingEntity foe) || !foe.isAlive() || player.isSpectator()) {
			return yaw;
		}
		if (minecraft.crosshairPickEntity == foe) {
			// (on them already: nothing to pull)
			return yaw;
		}
		Vec3 eye = player.getEyePosition();
		Vec3 at = new Vec3(foe.getX(), foe.getY() + foe.getBbHeight() * 0.6, foe.getZ());
		Vec3 to = at.subtract(eye);
		double flat = Math.sqrt(to.x * to.x + to.z * to.z);
		if (to.length() > RANGE || flat < 1.0E-3) {
			return yaw;
		}
		double yawOff = Mth.wrapDegrees(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG - 90.0 - player.getYRot());
		double pitchOff = -Mth.atan2(to.y, flat) * Mth.RAD_TO_DEG - player.getXRot();
		if (Math.sqrt(yawOff * yawOff + pitchOff * pitchOff) > CONE) {
			return yaw;
		}
		long ms = System.currentTimeMillis();
		double handYaw = yaw * TURN_UNIT, handPitch = pitch * TURN_UNIT;
		// turning away from them by hand: the pull lets go a moment
		if (handYaw * yawOff + handPitch * pitchOff < 0.0 && Math.hypot(handYaw, handPitch) > HAND_AWAY) {
			letGoUntil = ms + LET_GO_MS;
		}
		if (ms < letGoUntil || !player.hasLineOfSight(foe)) {
			return yaw;
		}
		double share = 1.0 - Math.exp(-RATE * dt);
		double stepYaw = yawOff * share, stepPitch = pitchOff * share;
		double step = Math.hypot(stepYaw, stepPitch), most = MAX_SPEED * dt;
		if (step > most) {
			stepYaw *= most / step;
			stepPitch *= most / step;
		}
		pitchExtra = stepPitch / TURN_UNIT;
		return yaw + stepYaw / TURN_UNIT;
	}

	/** The mouse's pitch turn this frame, with the pull's worked out by {@link #yaw}. */
	public static double pitch(double pitch) {
		double extra = pitchExtra;
		pitchExtra = 0.0;
		return pitch + extra;
	}
}
