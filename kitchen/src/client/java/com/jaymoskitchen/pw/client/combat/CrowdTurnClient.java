package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.KMth;
import com.jaymoskitchen.pw.combat.Crowds;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * The parry's turn to the next blow on this side ({@link Crowds.Turn}; docs/Crowd-Fights-Plan.md, step 7): your view comes
 * round to the next attacker over {@link Crowds#TURN_TICKS_EASED} ticks, eased in and out, instead of snapping there. A
 * mouse moved meanwhile still counts: each tick only closes part of what's left.
 */
public final class CrowdTurnClient {
	private static int target = -1;
	private static int ticks;

	private CrowdTurnClient() {
	}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(Crowds.Turn.TYPE, (payload, context) -> {
			target = payload.target();
			ticks = 0;
		});
		ClientTickEvents.END_CLIENT_TICK.register(CrowdTurnClient::tick);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (target < 0 || player == null || minecraft.level == null) {
			target = -1;
			return;
		}
		Entity next = minecraft.level.getEntity(target);
		if (next == null || !next.isAlive() || ticks >= Crowds.TURN_TICKS_EASED) {
			target = -1;
			return;
		}
		ticks++;
		Vec3 to = next.getEyePosition().subtract(player.getEyePosition());
		float yaw = (float)(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
		float pitch = (float)(-Mth.atan2(to.y, to.horizontalDistance()) * Mth.RAD_TO_DEG);
		// the share of what's left to close this tick, so the whole turn follows a smoothstep over the ticks
		float done = ease((ticks - 1) / (float)Crowds.TURN_TICKS_EASED), now = ease(ticks / (float)Crowds.TURN_TICKS_EASED);
		float share = done >= 1.0F ? 1.0F : (now - done) / (1.0F - done);
		float newYaw = player.getYRot() + Mth.wrapDegrees(yaw - player.getYRot()) * share;
		float newPitch = KMth.clamp(player.getXRot() + (pitch - player.getXRot()) * share, -90.0F, 90.0F);
		player.setYRot(newYaw);
		player.setYHeadRot(newYaw);
		player.setXRot(newPitch);
	}

	private static float ease(float t) {
		t = KMth.clamp(t, 0.0F, 1.0F);
		return t * t * (3.0F - 2.0F * t);
	}
}
