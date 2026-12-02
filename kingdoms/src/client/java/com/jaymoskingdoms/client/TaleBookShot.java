package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.mixin.tweaks.BookViewScreenAccessor;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The client half of {@code TaleBooks}' last page (Andy's beat sheet, 2026-12-02: "reading the last page triggers a short
 * shot of where it points (the fork, the ford) as if remembered"). A tale's book has just started its tale; once you've
 * turned to its last page and closed it, the view turns that way and drifts out a little, lifted, in a warm haze with thin
 * bars, as a thing remembered, then comes back. The field of view never changes.
 */
public final class TaleBookShot {
	/** How long the shot lasts, and its ease in and out (ticks); how long after the tale begins it may still come (ticks). */
	static final int TICKS = 60, EASE = 14, ARMED_TICKS = 20 * 120;
	/** How far the camera drifts out that way, and up (blocks). */
	static final double OUT = 4.0, UP = 1.5, WALL_MARGIN = 0.3;
	/** The bars (share of the screen's height); the haze's depth (share), strength (0-255) and colour (warm, old paper). */
	static final float BAR_SHARE = 0.08F, HAZE_SHARE = 0.22F;
	static final int HAZE_ALPHA = 0x70, HAZE_BANDS = 12, HAZE_COLOR = 0xC9A66B;

	private static @Nullable Vec3 target;
	private static int armed, tick = -1;
	private static boolean lastPage;

	private TaleBookShot() {
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(com.jaymoskingdoms.TaleBooks.Shot.TYPE, (payload, context) -> {
			target = new Vec3(payload.x(), payload.y(), payload.z());
			armed = ARMED_TICKS;
			lastPage = false;
			// (a book opened in the hand is read now: the start comes as it opens)
			lastPage = onLast(context.client());
		});
		ClientTickEvents.END_CLIENT_TICK.register(TaleBookShot::tick);
		HudElementRegistry.addLast(JaymosKingdoms.id("tale_book_shot"), (HudElement)TaleBookShot::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			target = null;
			tick = -1;
		});
	}

	private static boolean onLast(Minecraft minecraft) {
		return minecraft.gui.screen() instanceof BookViewScreen book && book instanceof BookViewScreenAccessor pages
			&& pages.jaymoskingdoms$currentPage() >= pages.jaymoskingdoms$numPages() - 1;
	}

	private static void tick(Minecraft minecraft) {
		if (tick >= 0 && !minecraft.isPaused() && ++tick >= TICKS) {
			tick = -1;
			target = null;
		}
		if (target == null || tick >= 0) {
			return;
		}
		if (--armed <= 0) {
			target = null;
			return;
		}
		if (minecraft.gui.screen() instanceof BookViewScreen) {
			lastPage |= onLast(minecraft);
		} else if (lastPage && minecraft.gui.screen() == null && minecraft.player != null) {
			// (closed on the last page: remembered)
			tick = 0;
			minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.AMETHYST_BLOCK_RESONATE, 0.6F, 0.6F));
		}
	}

	/** How far in the shot is (0 to 1, eased). */
	private static float amount(float partialTicks) {
		if (tick < 0) {
			return 0.0F;
		}
		float t = tick + partialTicks;
		float k = Math.min(Math.min(t / EASE, (TICKS - t) / EASE), 1.0F);
		k = Mth.clamp(k, 0.0F, 1.0F);
		return k * k * (3.0F - 2.0F * k);
	}

	/** Where the camera is and which way it looks this frame ({x, y, z, yaw, pitch}), or null when there's no shot. */
	public static double @Nullable [] view(Minecraft minecraft, float partialTicks) {
		LocalPlayer self = minecraft.player;
		float k = amount(partialTicks);
		Vec3 aim = target;
		if (k <= 0.0F || aim == null || self == null || minecraft.getCameraEntity() != self || minecraft.gui.screen() != null) {
			return null;
		}
		Vec3 eyes = self.getEyePosition(partialTicks);
		Vec3 to = aim.subtract(eyes).multiply(1.0, 0.0, 1.0);
		if (to.lengthSqr() < 1.0E-3) {
			return null;
		}
		Vec3 flat = to.normalize();
		Vec3 pos = clipped(self, eyes, eyes.add(flat.scale(OUT * k)).add(0.0, UP * k, 0.0));
		Vec3 ahead = Vec3.directionFromRotation(self.getViewXRot(partialTicks), self.getViewYRot(partialTicks));
		// (looking that way, a little down the land toward it)
		Vec3 dir = ahead.lerp(flat.add(0.0, -0.12, 0.0).normalize(), k).normalize();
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
		// a warm haze over the whole view, thicker at the rim: remembered, not seen
		graphics.fill(0, 0, width, height, Math.round(0x22 * k) << 24 | HAZE_COLOR);
		int deep = Math.round(height * HAZE_SHARE);
		for (int b = 0; b < HAZE_BANDS; b++) {
			int alpha = Math.round(HAZE_ALPHA * k * (HAZE_BANDS - b) / HAZE_BANDS / 2.0F);
			int in = deep * b / HAZE_BANDS, out = deep * (b + 1) / HAZE_BANDS;
			int color = alpha << 24 | HAZE_COLOR;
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
