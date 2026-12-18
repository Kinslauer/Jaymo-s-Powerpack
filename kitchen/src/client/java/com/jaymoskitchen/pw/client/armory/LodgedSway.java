package com.jaymoskitchen.pw.client.armory;

import com.jaymoskitchen.pw.armory.LodgedHurts;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

/**
 * A blade stuck in your head swims your view ({@link LodgedHurts#headSway}): it drifts, as Powers' spin dizziness does,
 * easing in and out as blades go in and come out.
 */
public final class LodgedSway {
	/** How far the view drifts at full sway (degrees a tick), and how fast the sway eases in and out (a tick). */
	static final float YAW_SWAY = 1.6F, PITCH_SWAY = 0.6F, EASE = 0.08F;
	private static float sway;

	private LodgedSway() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(LodgedSway::tick);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || !player.isAlive() || player.isSpectator()) {
			sway = 0.0F;
			return;
		}
		float target = LodgedHurts.headSway(player);
		sway = target > sway ? Math.min(target, sway + EASE) : Math.max(target, sway - EASE);
		if (sway <= 0.0F) {
			return;
		}
		float t = player.tickCount;
		player.setYRot(player.getYRot() + Mth.sin(t * 0.15F) * YAW_SWAY * sway);
		player.setXRot(Mth.clamp(player.getXRot() + Mth.sin(t * 0.09F + 1.0F) * PITCH_SWAY * sway, -90.0F, 90.0F));
	}
}
