package com.jaymoskitchen.client.climate;

import com.jaymoskitchen.climate.BodyHeat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

/**
 * Heatstroke on your own screen (Andy's Cold Sweat picks, 2026-12-24; Cold Sweat's heat sway and blur, by Mikul, written
 * afresh): from {@link BodyHeat#OVERHEATING} the view drifts slowly as if drunk on the heat, a little at first and up to
 * {@link #SWAY} degrees at the hottest, and the field of view slowly swells and eases back by up to {@link #SWELL} of it,
 * which blurs the edges of what you see. The drift follows the Distortion Effects slider and the shake strength, the swell
 * the FOV Effects slider; Reduced motion stops both ({@link com.jaymoskitchen.client.MotionPrefs}). The red hazy edges
 * stay as they are ({@code ClimateHud}). Through {@code ShiverCameraMixin} and {@code ShiverFovMixin}, after the shiver.
 */
public final class HeatSway {
	/** At the hottest: the drift's reach (degrees) and the view's swell (share of the field of view). */
	static final float SWAY = 2.5F, SWELL = 0.03F;
	/** How fast the drift and the swell go (radians a tick): slow, so it reads as heavy heat, not a shake. */
	static final float DRIFT_RATE = 0.035F, SWELL_RATE = 0.05F;
	/** How fast the strength follows the heat (share a tick). */
	static final float EASE = 0.03F;

	private static float strength, lastStrength;

	private HeatSway() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			lastStrength = strength;
			float target = 0.0F;
			if (client.player != null && !client.isPaused()) {
				float body = BodyHeat.body(client.player);
				target = Mth.clamp((body - BodyHeat.OVERHEATING) / (BodyHeat.MAX - BodyHeat.OVERHEATING), 0.0F, 1.0F);
			}
			strength += (target - strength) * EASE;
			if (target == 0.0F && strength < 0.01F) {
				strength = 0.0F;
			}
		});
	}

	private static float strength(float partialTicks) {
		return Mth.lerp(partialTicks, lastStrength, strength);
	}

	/** The field of view {@code fov}, swelling slowly in the heat. */
	public static float fov(float fov, float partialTicks) {
		float s = strength(partialTicks);
		Minecraft minecraft = Minecraft.getInstance();
		if (s <= 0.0F || minecraft.player == null || com.jaymoskitchen.client.MotionPrefs.reduced()) {
			return fov;
		}
		float time = minecraft.player.tickCount + partialTicks;
		float swell = SWELL * s * (0.5F + 0.5F * Mth.sin(time * SWELL_RATE));
		return fov * (1.0F + swell * minecraft.options.fovEffectScale().get().floatValue());
	}

	/** The view's slow drift, on its pose. */
	public static void applyCamera(PoseStack poseStack, float partialTicks) {
		float s = strength(partialTicks);
		Minecraft minecraft = Minecraft.getInstance();
		if (s <= 0.0F || minecraft.player == null || com.jaymoskitchen.client.MotionPrefs.reduced()) {
			return;
		}
		float amount = SWAY * s * minecraft.options.screenEffectScale().get().floatValue() * com.jaymoskitchen.client.MotionPrefs.shake();
		if (amount <= 0.0F) {
			return;
		}
		float time = minecraft.player.tickCount + partialTicks;
		// two slow waves out of step for each axis, so the drift never settles into a pattern
		float yaw = (Mth.sin(time * DRIFT_RATE) * 0.65F + Mth.sin(time * DRIFT_RATE * 1.9F + 2.1F) * 0.35F) * amount;
		float pitch = (Mth.sin(time * DRIFT_RATE * 0.8F + 0.7F) * 0.6F + Mth.sin(time * DRIFT_RATE * 1.4F + 4.0F) * 0.4F) * amount * 0.5F;
		float roll = Mth.sin(time * DRIFT_RATE * 0.6F + 1.1F) * amount * 0.4F;
		poseStack.rotateDegrees(Axis.YP, yaw);
		poseStack.rotateDegrees(Axis.XP, pitch);
		poseStack.rotateDegrees(Axis.ZP, roll);
	}
}
