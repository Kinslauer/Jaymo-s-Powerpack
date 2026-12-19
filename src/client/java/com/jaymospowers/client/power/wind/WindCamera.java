package com.jaymospowers.client.power.wind;

import com.jaymospowers.client.ScreenShake;
import net.minecraft.util.Mth;

/**
 * Purely visual camera effects for the local flyer: shakes (take-off, sonic boom, impacts; through the shared
 * {@link ScreenShake}), a steady tremble at sonic speed (stilled by Reduced motion, scaled by the shake strength), and a
 * speed FOV boost. Applied by {@code CameraMixin} and
 * {@code AbstractClientPlayerMixin}; the player's real aim is never touched.
 */
public final class WindCamera {
	/** Shake ceiling, in degrees, whatever asks for it. */
	private static final float MAX_SHAKE = 3.0F;
	/** Extra FOV at top cruise speed (0.15 = +15%), scaled by the FOV-effects slider. */
	static final float MAX_FOV_BOOST = 0.15F;

	/** A steady tremble on top (sonic flight), degrees. */
	private static float tremble;
	private static float fovBoost;
	private static int ticks;

	private WindCamera() {
	}

	/** Shake the screen by up to {@code degrees}, fading out over {@code duration} ticks (see ScreenShake). */
	public static void shake(float degrees, int duration) {
		ScreenShake.add(Math.min(degrees, MAX_SHAKE), duration, null);
	}

	static void setTremble(float degrees) {
		tremble = degrees;
	}

	/** 0..1 share of {@link #MAX_FOV_BOOST}. */
	static void setFovTarget(float target) {
		fovBoost += (target * MAX_FOV_BOOST - fovBoost) * 0.15F;
	}

	static void tick() {
		ticks++;
	}

	static void reset() {
		tremble = 0.0F;
		fovBoost = 0.0F;
	}

	/** {yaw, pitch} offsets in degrees for this frame (the tremble), or null when the camera is still. */
	public static float[] offsets(float partialTicks) {
		// Reduced motion stills it, and the screen shake strength scales it (Andy's accessibility picks, 2026-12-19)
		float amplitude = com.jaymospowers.client.MotionSettings.reduced() ? 0.0F : tremble * ScreenShake.intensity();
		if (amplitude < 0.01F) {
			return null;
		}
		float t = ticks + partialTicks;
		float yaw = amplitude * (Mth.sin(t * 2.9F) * 0.6F + Mth.sin(t * 5.3F + 1.2F) * 0.4F);
		float pitch = amplitude * (Mth.sin(t * 3.7F + 2.1F) * 0.6F + Mth.sin(t * 6.1F + 0.4F) * 0.4F);
		return new float[] {yaw, pitch};
	}

	/** Multiplier for the field of view (1 = none), before the FOV-effects slider. Read once a tick by the camera, which smooths it. */
	public static float fovMultiplier() {
		return 1.0F + fovBoost;
	}
}
