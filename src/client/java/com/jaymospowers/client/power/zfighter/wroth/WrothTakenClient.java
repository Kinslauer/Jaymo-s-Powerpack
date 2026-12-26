package com.jaymospowers.client.power.zfighter.wroth;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.wroth.WrothUrge;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec3;

/** While the urge has you ({@link WrothUrge.Taken}): your legs and your eyes go after the one it picked, with a red edge to everything. */
public final class WrothTakenClient {
	/** How fast it turns your head (degrees a tick), and how near is near enough to stop walking (blocks). */
	private static final float TURNS = 14.0F;
	private static final double NEAR = 1.6;
	/** The red edge: how many bands of it, how wide each is (gui pixels) and how strong at the rim. */
	private static final int BANDS = 14, BAND = 4, RIM = 150;

	private static int target = -1, left;

	private WrothTakenClient() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(WrothUrge.Taken.TYPE, (taken, context) -> {
			target = taken.target();
			left = taken.ticks();
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> left = 0);
		ClientTickEvents.END_CLIENT_TICK.register(WrothTakenClient::tick);
		HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS, JaymosPowers.id("wroth_taken"), WrothTakenClient::render);
	}

	/** Whether it has you: your walking keys do nothing. */
	public static boolean has() {
		return left > 0;
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (left <= 0 || player == null || minecraft.isPaused()) {
			return;
		}
		left--;
		Entity after = after(player);
		if (after == null) {
			return;
		}
		Vec3 to = after.getEyePosition().subtract(player.getEyePosition());
		float yaw = (float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F, pitch = (float) -(Mth.atan2(to.y, to.horizontalDistance()) * Mth.RAD_TO_DEG);
		player.setYRot(player.getYRot() + Mth.clamp(Mth.wrapDegrees(yaw - player.getYRot()), -TURNS, TURNS));
		player.setXRot(Mth.clamp(player.getXRot() + Mth.clamp(pitch - player.getXRot(), -TURNS, TURNS), -90.0F, 90.0F));
	}

	private static Entity after(LocalPlayer player) {
		return player.level().getEntity(target);
	}

	/** The keys it presses for you: at the one it's after, over whatever's in the way. */
	public static Input keys(LocalPlayer player) {
		Entity after = after(player);
		boolean walks = after != null && after.distanceTo(player) > NEAR;
		boolean climbs = player.horizontalCollision || player.isInWater();
		return new Input(walks, false, false, false, walks && climbs, false, walks);
	}

	private static void render(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		if (left <= 0) {
			return;
		}
		int w = graphics.guiWidth(), h = graphics.guiHeight();
		float beat = 0.75F + 0.25F * Mth.sin((left - delta.getGameTimeDeltaPartialTick(false)) * 0.35F);
		for (int i = 0; i < BANDS; i++) {
			int alpha = Math.round(RIM * beat * (1.0F - i / (float) BANDS) * (1.0F - i / (float) BANDS)), colour = alpha << 24 | 0x5A0606, at = i * BAND;
			graphics.fill(at, at, w - at, at + BAND, colour);
			graphics.fill(at, h - at - BAND, w - at, h - at, colour);
			graphics.fill(at, at + BAND, at + BAND, h - at - BAND, colour);
			graphics.fill(w - at - BAND, at + BAND, w - at, h - at - BAND, colour);
		}
	}
}
