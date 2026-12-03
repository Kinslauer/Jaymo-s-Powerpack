package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.WrittenStarts;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Waking in a written start (Andy's beat sheet, 2026-12-02: "waking shot from the bed, the room seen first, then
 * control"). Once the loading screen is gone: black, then the eyes open low, lying, looking up; the view turns slowly
 * across the room; then it rises to your own eyes and is yours. Moving cuts it short (it glides up to your eyes at once).
 * The field of view never changes.
 */
public final class WakeShot {
	/** The beats (shares of the whole): eyes opening, looking round, rising; how long a cut-short glide up takes (ticks). */
	static final float OPEN = 0.2F, ROUND = 0.65F;
	static final int CUT_TICKS = 10;
	/** Lying: how high the eyes are (blocks) and how far up they look at first (degrees); how far round the room they turn. */
	static final double LYING = 0.35;
	static final float LOOK_UP = -55.0F, ROUND_DEGREES = 70.0F;
	static final float BAR_SHARE = 0.07F;

	private static int ticks, tick = -1, waitIn, cutAt = -1;

	private WakeShot() {
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(WrittenStarts.Woke.TYPE, (payload, context) -> {
			ticks = payload.ticks();
			tick = -1;
			waitIn = 1;
			cutAt = -1;
		});
		ClientTickEvents.END_CLIENT_TICK.register(WakeShot::tick);
		HudElementRegistry.addLast(JaymosKingdoms.id("wake_shot"), (HudElement)WakeShot::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			tick = -1;
			waitIn = 0;
		});
	}

	private static void tick(Minecraft minecraft) {
		if (waitIn > 0) {
			// (it begins once they're in the world, past the loading screen)
			if (minecraft.player != null && minecraft.gui.screen() == null && ++waitIn > 10) {
				waitIn = 0;
				tick = 0;
			}
			return;
		}
		if (tick < 0 || minecraft.isPaused()) {
			return;
		}
		if (cutAt < 0 && minecraft.options.keyUp.isDown() || cutAt < 0 && (minecraft.options.keyDown.isDown() || minecraft.options.keyLeft.isDown()
			|| minecraft.options.keyRight.isDown() || minecraft.options.keyJump.isDown())) {
			cutAt = tick;
		}
		if (++tick >= ticks || cutAt >= 0 && tick - cutAt >= CUT_TICKS) {
			tick = -1;
		}
	}

	/** Where the camera is and which way it looks this frame ({x, y, z, yaw, pitch}), or null when there's no shot. */
	public static double @Nullable [] view(Minecraft minecraft, float partialTicks) {
		LocalPlayer self = minecraft.player;
		if (tick < 0 || self == null || minecraft.getCameraEntity() != self || minecraft.gui.screen() != null) {
			return null;
		}
		float t = Mth.clamp((tick + partialTicks) / ticks, 0.0F, 1.0F);
		Vec3 eyes = self.getEyePosition(partialTicks);
		Vec3 feet = self.getPosition(partialTicks);
		float yaw = self.getViewYRot(partialTicks), pitch = self.getViewXRot(partialTicks);
		// lying, looking up; then round the room, low; then up to your own eyes and look
		float lieYaw, liePitch;
		double rise;
		if (t < OPEN) {
			lieYaw = yaw - ROUND_DEGREES / 2;
			liePitch = LOOK_UP;
			rise = 0.0;
		} else if (t < ROUND) {
			float k = ease((t - OPEN) / (ROUND - OPEN));
			lieYaw = yaw - ROUND_DEGREES / 2 + ROUND_DEGREES * k;
			liePitch = Mth.lerp(k, LOOK_UP, 5.0F);
			rise = 0.0;
		} else {
			lieYaw = yaw + ROUND_DEGREES / 2;
			liePitch = 5.0F;
			rise = ease((t - ROUND) / (1.0F - ROUND));
		}
		if (cutAt >= 0) {
			rise = Math.max(rise, ease(Mth.clamp((tick - cutAt + partialTicks) / CUT_TICKS, 0.0F, 1.0F)));
		}
		double y = Mth.lerp(rise, feet.y + LYING, eyes.y);
		float viewYaw = Mth.rotLerp((float)rise, lieYaw, yaw);
		float viewPitch = Mth.lerp((float)rise, liePitch, pitch);
		return new double[] {eyes.x, y, eyes.z, viewYaw, viewPitch};
	}

	private static float ease(float k) {
		k = Mth.clamp(k, 0.0F, 1.0F);
		return k * k * (3.0F - 2.0F * k);
	}

	private static void render(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		if (tick < 0 && waitIn <= 0) {
			return;
		}
		int width = graphics.guiWidth(), height = graphics.guiHeight();
		if (waitIn > 0) {
			graphics.fill(0, 0, width, height, 0xFF000000);
			return;
		}
		float t = (tick + delta.getGameTimeDeltaPartialTick(false)) / ticks;
		// eyes opening: black lifting, slowly, from the middle out
		float open = Mth.clamp(t / OPEN, 0.0F, 1.0F);
		if (cutAt >= 0) {
			open = 1.0F;
		}
		int lid = Math.round(height / 2.0F * (1.0F - ease(open)));
		if (lid > 0) {
			graphics.fill(0, 0, width, lid, 0xFF000000);
			graphics.fill(0, height - lid, width, height, 0xFF000000);
		}
		float k = 1.0F - ease(Mth.clamp((t - ROUND) / (1.0F - ROUND), 0.0F, 1.0F));
		int bar = Math.round(height * BAR_SHARE * k);
		if (bar > 0) {
			graphics.fill(0, 0, width, bar, 0xFF000000);
			graphics.fill(0, height - bar, width, height, 0xFF000000);
		}
	}
}
