package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.KMth;
import com.jaymoskitchen.pw.JaymosPowers;
import com.jaymoskitchen.pw.client.LockOnClient;
import com.jaymoskitchen.pw.combat.Poise;
import com.jaymoskitchen.pw.combat.Vulnerable;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/**
 * (2026-12-09) The locked-on foe's posture bar ({@link Poise}), top middle of the screen. Andy: "there should be a sekiro
 * like posture bar that you can break", and on his page: only the foe you're locked on to, at the top middle (b2); none of
 * your own (b3); white, orange, red as it fills, flashing when one more of your blows would break it (b6). It fills from
 * both ends toward the middle, and fades out a moment after it has drained back. No words.
 */
public final class PostureBar {
	/** Its size (gui pixels) and how far down from the top. */
	static final int WIDTH = 120, HEIGHT = 4, TOP = 6;
	/** How long it lingers after draining to nothing, then fades (ticks). */
	static final int LINGER = 40, FADE = 20;
	/** The flash: on and off this many ticks each. */
	static final int FLASH = 3;
	static final int WHITE = 0xF2F2F2, ORANGE = 0xF29A2E, RED = 0xD8322B, BACK = 0x101010, EMPTY = 0x3A3A3A;

	private static int shownId = -1;
	private static long lastFilled = Long.MIN_VALUE;
	private static float lastFill;

	private PostureBar() {
	}

	public static void init() {
		HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS, JaymosPowers.id("posture_bar"), PostureBar::render);
	}

	private static void render(GuiGraphicsExtractor graphics) {
		DeltaTracker delta = net.minecraft.client.Minecraft.getInstance().getDeltaTracker();
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || minecraft.level == null) {
			return;
		}
		LivingEntity target = LockOnClient.locked();
		long now = minecraft.level.getGameTime();
		if (target == null || !target.isAlive()) {
			shownId = -1;
			return;
		}
		if (target.getId() != shownId) {
			shownId = target.getId();
			lastFilled = Long.MIN_VALUE;
			lastFill = 0.0F;
		}
		boolean broken = Vulnerable.broken(target);
		float fill = broken ? 1.0F : Poise.fill(target);
		if (fill > 0.0F) {
			lastFilled = now;
			lastFill = fill;
		} else if (lastFilled == Long.MIN_VALUE || now - lastFilled > LINGER + FADE) {
			return;
		}
		float alpha = fill > 0.0F ? 1.0F : 1.0F - KMth.clamp((now - lastFilled - LINGER) / (float) FADE, 0.0F, 1.0F);
		float shown = fill > 0.0F ? fill : Math.max(0.0F, lastFill * (1.0F - KMth.clamp((now - lastFilled) / (float) LINGER, 0.0F, 1.0F)));
		int x = graphics.guiWidth() / 2 - WIDTH / 2, y = TOP;
		int a = Math.round(alpha * 255.0F) << 24;
		graphics.fill(x - 1, y - 1, x + WIDTH + 1, y + HEIGHT + 1, a | BACK);
		graphics.fill(x, y, x + WIDTH, y + HEIGHT, a | EMPTY);
		// from both ends toward the middle
		int half = Math.round(WIDTH / 2.0F * KMth.clamp(shown, 0.0F, 1.0F));
		int colour = colour(shown);
		boolean flash = broken || !broken && Poise.onEdge(target, minecraft.player);
		if (flash && (now / FLASH) % 2 == 0) {
			colour = broken ? WHITE : RED;
		}
		if (half > 0) {
			graphics.fill(x, y, x + half, y + HEIGHT, a | colour);
			graphics.fill(x + WIDTH - half, y, x + WIDTH, y + HEIGHT, a | colour);
		}
		// the middle mark, where the two halves meet as it breaks
		graphics.fill(x + WIDTH / 2, y - 1, x + WIDTH / 2 + 1, y + HEIGHT + 1, a | (broken ? RED : 0x8A8A8A));
	}

	/** White, orange, red as it fills. */
	static int colour(float fill) {
		if (fill < 0.5F) {
			return lerp(WHITE, ORANGE, fill / 0.5F);
		}
		return lerp(ORANGE, RED, KMth.clamp((fill - 0.5F) / 0.4F, 0.0F, 1.0F));
	}

	private static int lerp(int from, int to, float t) {
		int r = Math.round(Mth.lerp(t, from >> 16 & 0xFF, to >> 16 & 0xFF));
		int g = Math.round(Mth.lerp(t, from >> 8 & 0xFF, to >> 8 & 0xFF));
		int b = Math.round(Mth.lerp(t, from & 0xFF, to & 0xFF));
		return r << 16 | g << 8 | b;
	}
}
