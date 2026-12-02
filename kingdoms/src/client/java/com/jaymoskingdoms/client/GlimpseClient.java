package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Glimpses;
import com.jaymoskingdoms.JaymosKingdoms;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The client half of {@link Glimpses}: a sound for noticing or not, and, noticed, a subtle film of it. Thin bars, the
 * camera eased a little way from your eyes toward it and turned onto it (a dolly in; the field of view never changes),
 * the edges of the view softened in a pale haze; then it eases back. You keep moving through it.
 */
public final class GlimpseClient {
	/** The bars' height (share of the screen's height); how far toward it the camera goes (share of the way, and at most, blocks). */
	static final float BAR_SHARE = 0.06F;
	static final double DOLLY_SHARE = 0.3, DOLLY_MOST = 3.0, WALL_MARGIN = 0.3;
	/** How long the ease in and out take (ticks); the haze's depth (share of the screen) and strength (0-255). */
	static final int EASE = 8;
	static final float HAZE_SHARE = 0.16F;
	static final int HAZE_ALPHA = 0x48, HAZE_BANDS = 10;

	private static int entity = -1, tick, ticks;
	private static Vec3 at = Vec3.ZERO;
	private static boolean hazed = true;

	private GlimpseClient() {
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(Glimpses.Glimpse.TYPE, (payload, context) -> start(context.client(), payload));
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (ticks > 0 && !minecraft.isPaused() && ++tick >= ticks) {
				ticks = 0;
			}
		});
		HudElementRegistry.addLast(JaymosKingdoms.id("glimpse"), (HudElement)GlimpseClient::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ticks = 0);
	}

	private static void start(Minecraft minecraft, Glimpses.Glimpse g) {
		if (g.seen()) {
			// (noticed: a soft bright note, and the moment filmed; shown on purpose, only the film)
			if (!g.shown()) {
				minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.AMETHYST_BLOCK_CHIME, 1.5F, 0.7F));
			}
			hazed = !g.shown();
			entity = g.entityId();
			at = new Vec3(g.x(), g.y(), g.z());
			tick = 0;
			ticks = Math.max(EASE * 2 + 1, g.ticks());
		} else {
			// (missed: a dull one, and nothing to see)
			minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BASS.value(), 0.6F, 0.35F));
		}
	}

	/** How far in the film is (0-1, eased in and out). */
	private static float amount(float partialTicks) {
		if (ticks <= 0) {
			return 0.0F;
		}
		float t = tick + partialTicks;
		float k = Math.min(t / EASE, (ticks - t) / EASE);
		k = Mth.clamp(k, 0.0F, 1.0F);
		return k * k * (3.0F - 2.0F * k);
	}

	/** Where the camera is and which way it looks this frame ({x, y, z, yaw, pitch}), or null when there's no glimpse. */
	public static double @Nullable [] view(Minecraft minecraft, float partialTicks) {
		LocalPlayer self = minecraft.player;
		float k = amount(partialTicks);
		if (k <= 0.0F || self == null || minecraft.level == null || minecraft.getCameraEntity() != self || minecraft.gui.screen() != null) {
			return null;
		}
		Entity e = entity >= 0 ? minecraft.level.getEntity(entity) : null;
		Vec3 focus = e != null ? e.getEyePosition(partialTicks) : at;
		Vec3 eyes = self.getEyePosition(partialTicks);
		Vec3 to = focus.subtract(eyes);
		double far = to.length();
		if (far < 1.0E-3) {
			return null;
		}
		Vec3 pos = clipped(self, eyes, eyes.add(to.normalize().scale(Math.min(DOLLY_MOST, far * DOLLY_SHARE) * k)));
		Vec3 ahead = Vec3.directionFromRotation(self.getViewXRot(partialTicks), self.getViewYRot(partialTicks));
		Vec3 dir = ahead.lerp(to.normalize(), k).normalize();
		return new double[] {pos.x, pos.y, pos.z, Math.toDegrees(Math.atan2(-dir.x, dir.z)), Math.toDegrees(-Math.asin(Mth.clamp(dir.y, -1.0, 1.0)))};
	}

	private static Vec3 clipped(LocalPlayer self, Vec3 from, Vec3 want) {
		HitResult hit = self.level().clip(new ClipContext(from, want, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, self));
		if (hit.getType() == HitResult.Type.MISS) {
			return want;
		}
		Vec3 back = hit.getLocation().subtract(from);
		double length = back.length();
		return length > WALL_MARGIN ? from.add(back.scale((length - WALL_MARGIN) / length)) : from;
	}

	private static void render(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		float k = amount(delta.getGameTimeDeltaPartialTick(false));
		if (k <= 0.0F) {
			return;
		}
		int width = graphics.guiWidth(), height = graphics.guiHeight();
		// the softened edges: a pale haze, thickest at the rim (not on something only shown you)
		int deep = Math.round(height * HAZE_SHARE);
		for (int b = 0; hazed && b < HAZE_BANDS; b++) {
			int alpha = Math.round(HAZE_ALPHA * k * (HAZE_BANDS - b) / HAZE_BANDS / 2.0F);
			int in = deep * b / HAZE_BANDS, out = deep * (b + 1) / HAZE_BANDS;
			int color = alpha << 24 | 0xD8D4CC;
			graphics.fill(0, in, width, out, color);
			graphics.fill(0, height - out, width, height - in, color);
			graphics.fill(in, out, out, height - out, color);
			graphics.fill(width - out, out, width - in, height - out, color);
		}
		int bar = Math.round(height * BAR_SHARE * k);
		graphics.fill(0, 0, width, bar, 0xFF000000);
		graphics.fill(0, height - bar, width, height, 0xFF000000);
	}
}
