package com.jaymospowers.client.hud;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.combat.Flourish;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

/**
 * The Flourish meter ({@link Flourish}) in the top-left rail ({@link HudZones#RAIL}, row {@link #ROW}): the tier's word
 * over a thin bar of how far into that tier you are, plus a pip for each tier reached. Only while the meter holds anything.
 * The word warms from grey-white (Keen) to gold (Legendary), and the bar flashes for {@link #FLASH_TICKS} on a new tier.
 */
public final class FlourishHud {
	/** The rail row: under the power badge, over kin sense. */
	public static final int ROW = 15;
	static final int W = 64, PAD = 3, BAR_H = 3, PIP = 3;
	static final int FLASH_TICKS = 12;
	/** Each tier's colour (none, Keen to Legendary). */
	static final int[] COLORS = {0xFFA8A8B8, 0xFFD8DCE4, 0xFF8FD0FF, 0xFFFF9A50, 0xFFE05050, 0xFFFFD54A};

	private static int lastTier;
	private static long flashUntil;

	private FlourishHud() {
	}

	/** From {@code JaymosPowersClient}. */
	public static void init() {
		HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, JaymosPowers.id("flourish"), FlourishHud::draw);
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (player == null) {
			return;
		}
		int points = Flourish.points(player);
		if (points <= 0) {
			lastTier = 0;
			return;
		}
		int tier = Flourish.tier(player);
		long now = player.level().getGameTime();
		if (tier > lastTier) {
			flashUntil = now + FLASH_TICKS;
		}
		lastTier = tier;
		int color = COLORS[tier];
		Component word = tier == 0 ? Component.translatable("jaymospowers.flourish.name")
			: Component.translatable("jaymospowers.flourish.tier." + tier);
		int w = Math.max(W, minecraft.font.width(word) + PIP * Flourish.TIERS * 2 + PAD * 3);
		int h = PAD + 9 + 2 + BAR_H + PAD;
		int[] at = HudZones.place(HudZones.RAIL, "jaymospowers:flourish", ROW, w, h);
		if (at == null) {
			return;
		}
		graphics.fill(at[0], at[1], at[0] + w, at[1] + h, HudStyle.PLATE_SOFT);
		graphics.text(minecraft.font, word, at[0] + PAD, at[1] + PAD, color, true);
		for (int i = 0; i < Flourish.TIERS; i++) {
			int px = at[0] + w - PAD - (Flourish.TIERS - i) * PIP * 2 + PIP;
			int py = at[1] + PAD + 3;
			graphics.fill(px, py, px + PIP, py + PIP, i < tier ? COLORS[i + 1] : HudStyle.TRACK);
		}
		int into = tier >= Flourish.TIERS ? Flourish.TIER_POINTS : points - tier * Flourish.TIER_POINTS;
		int bx = at[0] + PAD, by = at[1] + PAD + 9 + 2, bw = w - PAD * 2;
		graphics.fill(bx, by, bx + bw, by + BAR_H, HudStyle.TRACK);
		boolean flash = now < flashUntil && (now / 2) % 2 == 0;
		graphics.fill(bx, by, bx + Math.round(bw * into / (float)Flourish.TIER_POINTS), by + BAR_H, flash ? HudStyle.TEXT : color);
	}
}
