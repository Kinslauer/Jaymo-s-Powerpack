package com.jaymospowers.client.implant;

import com.jaymospowers.implant.GearFever;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

/**
 * Gear fever's shaky aim: at level 2 and up the view wavers a little around where the player points it. The wobble
 * is two slow waves, applied as the change since last tick, so it never drifts the aim away.
 */
public final class GearFeverClient {
	/** How far the view wavers, in degrees, at levels 2 and 3. */
	private static final float SHAKY = 0.8F, WORSE = 1.8F;
	private static float lastYaw, lastPitch;
	private static int age;

	private GearFeverClient() {
	}

	static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(GearFeverClient::tick);
	}

	private static void tick(Minecraft mc) {
		LocalPlayer player = mc.player;
		Integer level = player == null ? null : player.getAttached(GearFever.LEVEL);
		float amp = level == null || level < 2 || mc.isPaused() ? 0.0F : level >= 3 ? WORSE : SHAKY;
		// the game's Distortion Effects slider scales the waver (Andy's accessibility picks, 2026-12-19)
		amp *= com.jaymospowers.client.MotionSettings.distortion();
		age++;
		float yaw = amp * (Mth.sin(age * 0.23F) + 0.5F * Mth.sin(age * 0.71F + 1.3F));
		float pitch = amp * 0.6F * (Mth.sin(age * 0.31F + 0.7F) + 0.5F * Mth.sin(age * 0.89F));
		if (player != null && (amp > 0.0F || lastYaw != 0.0F || lastPitch != 0.0F)) {
			// with no fever the wave is zero, so this also eases the last of it back out
			player.setYRot(player.getYRot() + yaw - lastYaw);
			player.setXRot(Mth.clamp(player.getXRot() + pitch - lastPitch, -90.0F, 90.0F));
		}
		lastYaw = yaw;
		lastPitch = pitch;
	}
}
