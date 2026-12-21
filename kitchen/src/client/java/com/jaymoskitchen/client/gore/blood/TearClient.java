package com.jaymoskitchen.client.gore.blood;

import com.jaymoskitchen.blood.Tear;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;

/**
 * Limb by Limb's tear and bleeding in the Kitchen (Andy's picks, 2026-12-21), wired up: the server's {@link Tear}s, the
 * heartbeat's drips ({@link Heartbeat}), the bits of flesh ({@link FleshBits}), the jolt ({@link Jolt}, posed from
 * {@code LivingEntityRendererMixin}), the red flash ({@link RedFlash}) and the run down the side ({@link BloodRun}). Our own code.
 */
public final class TearClient {
	private static ClientLevel lastLevel;

	private TearClient() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(Tear.TYPE, (payload, context) -> TearEffects.on(payload));
		ClientTickEvents.END_CLIENT_TICK.register(TearClient::tick);
		LevelRenderEvents.COLLECT_SUBMITS.register(FleshBits::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> clear());
		RedFlash.register();
		BloodRun.register();
	}

	private static void clear() {
		Heartbeat.clear();
		FleshBits.clear();
		Jolt.clear();
		RedFlash.clear();
		BloodRun.clear();
		lastLevel = null;
	}

	private static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level != lastLevel) {
			// a new world or dimension: what was here is gone
			clear();
			lastLevel = level;
		}
		if (level == null || minecraft.isPaused()) {
			return;
		}
		RedFlash.tick();
		Heartbeat.tick(minecraft);
		BloodRun.tick();
		if (FleshBits.count() > 0) {
			if (Heartbeat.shown()) {
				FleshBits.tick(level);
			} else {
				FleshBits.clear();
			}
		}
	}
}
