package com.jaymospowers.client.aether;

import com.jaymospowers.aether.cloudsea.SkyDrift;
import com.jaymospowers.client.sound.PowerLoop;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;

/**
 * Andy: "Does the game tell you that you're in the cloud sea?" ... "A change of wind works". No words: crossing into the
 * Cloud Sea (up out of the Overworld's sky, or down out of the Aether) brings a gust, and while you're in it a steady high
 * wind blows, which dies away as you leave.
 * <p>
 * (Evenfall patch 2) While you drift down through the sky ({@link SkyDrift}) the wind rises around you, louder and a little
 * higher the longer the drift goes on, and the first-person view sways slowly, rolling and dipping like a leaf on the air
 * ({@link #applyCamera}, with the hurt bob in {@code ScreenShakeMixin}). Only the view moves: never the aim, and never the
 * field of view (Andy's film rule holds in play too).
 */
public final class CloudSeaWind {
	// ---- tuning ----
	/** The gust as you cross in. */
	static final float GUST_VOLUME = 0.6F, GUST_PITCH = 0.6F;
	/** The steady wind inside. */
	static final float WIND_VOLUME = 0.22F, WIND_PITCH = 0.55F;
	/** The drift's wind: from this volume and pitch as it starts, rising to the second pair once fully in. */
	static final float DRIFT_VOLUME = 0.25F, DRIFT_VOLUME_FULL = 0.6F, DRIFT_PITCH = 0.6F, DRIFT_PITCH_FULL = 0.85F;
	/** Ticks to go from no drift to a full one (the wind's rise and the sway's growth), and back again on landing. */
	static final float DRIFT_IN_TICKS = 50.0F, DRIFT_OUT_TICKS = 10.0F;
	/** The sway at its fullest: degrees of roll and of dip, and the ticks of each slow swing (not in step, so it never repeats). */
	static final float SWAY_ROLL = 3.5F, SWAY_PITCH = 1.5F, ROLL_PERIOD = 90.0F, PITCH_PERIOD = 63.0F;

	private static boolean inside;
	/** How far into a drift (0 none, 1 full), and its value last tick, for smooth frames between ticks. */
	private static float drift, driftBefore;
	/** Ticks counted while drifting, for the sway's swing. */
	private static int clock;

	private CloudSeaWind() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(CloudSeaWind::tick);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || minecraft.level == null) {
			inside = false;
			drift = driftBefore = 0.0F;
			SkyDrift.forgetClient();
			return;
		}
		if (minecraft.isPaused()) {
			return;
		}
		boolean now = AetherVeil.inCloudSea(player.getY());
		if (now && !inside) {
			player.level().playLocalSound(player, SoundEvents.BREEZE_WHIRL, SoundSource.AMBIENT, GUST_VOLUME, GUST_PITCH);
		}
		inside = now;
		PowerLoop.keep("cloud_sea.wind", SoundEvents.ELYTRA_FLYING, SoundSource.AMBIENT, player, () -> inside, new PowerLoop.Mix() {
			@Override
			public float volume() {
				return inside ? WIND_VOLUME : 0.0F;
			}

			@Override
			public float pitch() {
				return WIND_PITCH;
			}
		});

		driftBefore = drift;
		boolean drifting = SkyDrift.drifting(player);
		drift = drifting ? Math.min(1.0F, drift + 1.0F / DRIFT_IN_TICKS) : Math.max(0.0F, drift - 1.0F / DRIFT_OUT_TICKS);
		if (drift > 0.0F) {
			clock++;
		} else {
			clock = 0;
		}
		PowerLoop.keep("sky.drift", SoundEvents.ELYTRA_FLYING, SoundSource.AMBIENT, player, () -> drift > 0.0F, new PowerLoop.Mix() {
			@Override
			public float volume() {
				return Mth.lerp(drift, DRIFT_VOLUME, DRIFT_VOLUME_FULL) * Math.min(1.0F, drift * 4.0F);
			}

			@Override
			public float pitch() {
				return Mth.lerp(drift, DRIFT_PITCH, DRIFT_PITCH_FULL);
			}
		});
	}

	/** With the hurt bob: the drift's slow sway (first person only). */
	public static void applyCamera(PoseStack poseStack, float partialTicks) {
		float weight = Mth.lerp(partialTicks, driftBefore, drift);
		if (weight <= 0.0F || Minecraft.getInstance().options.getCameraType() != CameraType.FIRST_PERSON) {
			return;
		}
		weight = weight * weight * (3.0F - 2.0F * weight);
		float t = clock + partialTicks;
		poseStack.rotateDegrees(Axis.ZP, Mth.sin(t * Mth.TWO_PI / ROLL_PERIOD) * SWAY_ROLL * weight);
		poseStack.rotateDegrees(Axis.XP, Mth.sin(t * Mth.TWO_PI / PITCH_PERIOD) * SWAY_PITCH * weight);
	}
}
