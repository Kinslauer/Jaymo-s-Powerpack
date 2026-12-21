package com.jaymoskitchen.client.gore.blood;

import com.jaymoskitchen.JaymosKitchen;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

/**
 * The short red flash the one who loses a part sees (Andy's pick from Limb by Limb, 2026-12-21; our own code, after the
 * idea): the screen washes red at once and clears in {@link #TICKS}. Only with blood shown; Vanilla+ players never lose
 * parts, so there it never comes.
 */
final class RedFlash {
	/** How long it takes to clear (ticks), and how red it starts (alpha, 0 to 255). */
	static final int TICKS = 9, ALPHA = 0x70;
	/** Its colour (RGB): a dark blood red. */
	static final int COLOR = 0x8A0000;
	private static int left;

	private RedFlash() {
	}

	static void register() {
		HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS, JaymosKitchen.id("tear_flash"), RedFlash::draw);
	}

	static void flash() {
		left = TICKS;
	}

	static void clear() {
		left = 0;
	}

	static void tick() {
		if (left > 0) {
			left--;
		}
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		if (left <= 0) {
			return;
		}
		float share = Mth.clamp((left - delta.getGameTimeDeltaPartialTick(false)) / TICKS, 0.0F, 1.0F);
		int alpha = Math.round(ALPHA * share * share);
		if (alpha > 0) {
			graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), alpha << 24 | COLOR);
		}
	}
}
