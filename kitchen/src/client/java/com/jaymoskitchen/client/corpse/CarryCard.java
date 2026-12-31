package com.jaymoskitchen.client.corpse;

import com.jaymoskitchen.JaymosKitchen;
import com.jaymoskitchen.client.hud.HudStyle;
import com.jaymoskitchen.corpse.CorpseEntity;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;

/**
 * Vanilla+ (no Jaymo's Powers), Andy 2026-12-12: "when carrying anything, the possible actions should show like they do in
 * reason". The same card as Powers' hint cards (TipCard): a gold title and the actions under it, one to a line, wrapped,
 * in the top right corner. It comes up when you start dragging or carrying a body (or switch between the two), stays
 * {@link #STAY_MS} and fades. With Powers' body menu the old action-bar line and Powers' own card are used instead.
 */
public final class CarryCard {
	private static final int WIDTH = 170, PAD = 6, MARGIN = 4, STAY_MS = 9000, FADE_MS = 300;
	private static final String[] DRAG = {"heave", "search", "set_down", "let_go", "butcher"};
	/** (Andy's picks, 2026-12-18: a tap sets it down, a hold throws; no drop at the air any more) */
	private static final String[] CARRY = {"set_down", "throw", "search", "butcher"};
	/** What the card shows: 0 nothing, 1 dragging, 2 carrying. */
	private static int showing;
	private static long since;

	private CarryCard() {
	}

	public static void register() {
		HudElementRegistry.attachElementAfter(VanillaHudElements.CHAT, JaymosKitchen.id("carry_card"), CarryCard::draw);
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		int now = player == null || CorpseEntity.menuPresent ? 0
			: CorpseEntity.draggedBy(player) != null ? 1 : CorpseEntity.carriedBy(player) != null ? 2 : 0;
		long time = Util.getMillis();
		if (now != showing) {
			showing = now;
			since = time;
		}
		long shown = time - since;
		if (showing == 0 || shown >= STAY_MS) {
			return;
		}
		float fade = Math.min(1.0F, Math.min(shown, STAY_MS - shown) / (float)FADE_MS);
		if (fade * 255 < 8) {
			return;
		}
		Font font = minecraft.font;
		String what = showing == 1 ? "dragging" : "carrying";
		List<FormattedCharSequence> lines = new ArrayList<>();
		for (String action : showing == 1 ? DRAG : CARRY) {
			if (action.equals("butcher") && !com.jaymoskitchen.butchery.Butchery.on()) {
				// (no butchering in Vanilla+: nothing to lay it on a butcher block for)
				continue;
			}
			lines.addAll(font.split(Component.translatable("hint.jaymoskitchen.carry_card." + what + "." + action), WIDTH - 2 * PAD));
		}
		int h = PAD + 10 + lines.size() * 9 + PAD - 2;
		int x = graphics.guiWidth() - WIDTH - MARGIN, y = MARGIN - HudStyle.slide(fade);
		HudStyle.plate(graphics, x, y, WIDTH, h, fade(HudStyle.PLATE, fade), 0);
		HudStyle.frame(graphics, x, y, WIDTH, h, fade);
		graphics.fill(x, y, x + WIDTH, y + 1, fade(HudStyle.GOLD, fade));
		graphics.text(font, Component.translatable("hint.jaymoskitchen.carry_card." + what), x + PAD, y + PAD, fade(HudStyle.GOLD, fade), true);
		for (int i = 0; i < lines.size(); i++) {
			graphics.text(font, lines.get(i), x + PAD, y + PAD + 10 + i * 9, fade(HudStyle.TEXT, fade), true);
		}
	}

	private static int fade(int color, float share) {
		int alpha = Math.round(((color >>> 24) & 0xFF) * share);
		return alpha << 24 | color & 0xFFFFFF;
	}
}
