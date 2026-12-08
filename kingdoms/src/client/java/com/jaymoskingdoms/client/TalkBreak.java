package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-03, clip): "the villager got distracted by a creeper, but the talk didnt end. it should end immediately with
 * their last message lingering in your fov as a bubble for a second after it is ended abruptly like this." When a talk is
 * broken off from outside ({@link com.jaymoskingdoms.DialogueCue.Speaker#BROKEN}) the talk camera, its box and the answers
 * go at once, and the last thing they said stays a moment in a chat bubble on your screen: over their head where they are
 * in view, held inside the screen's edges where they aren't, in the look of words said to you ({@link SpeechBubbles}).
 */
public final class TalkBreak {
	/** How long the bubble stays whole, then how long it fades (milliseconds). */
	static final long LINGER_MS = 1000, FADE_MS = 300;
	/** How far over their head the bubble's tail points (blocks); how far it keeps off the screen's edges (GUI pixels). */
	static final double OVER_HEAD = 0.5;
	static final int EDGE = 12;
	/** The talk camera's bars, top and bottom, as a share of the screen: kept clear while they slide away. */
	static final float BARS = DialogueCinematic.BAR_SHARE;

	private static int speaker = -1;
	private static @Nullable List<FormattedCharSequence> rows;
	private static long shownAt;

	private TalkBreak() {
	}

	static void register() {
		HudElementRegistry.addLast(JaymosKingdoms.id("talk_break"), (HudElement) TalkBreak::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> rows = null);
	}

	/** {@code entityId}'s talk was broken off: {@code words}, the last they said, hang in view a moment. */
	static void linger(int entityId, Component words) {
		Font font = Minecraft.getInstance().font;
		speaker = entityId;
		rows = font.split(words, SpeechBubbles.WRAP_WIDTH);
		shownAt = Util.getMillis();
	}

	private static void render(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		List<FormattedCharSequence> lines = rows;
		Minecraft minecraft = Minecraft.getInstance();
		if (lines == null || lines.isEmpty() || minecraft.level == null || minecraft.player == null) {
			return;
		}
		long age = Util.getMillis() - shownAt;
		if (age >= LINGER_MS + FADE_MS || age < 0) {
			rows = null;
			return;
		}
		float fade = age <= LINGER_MS ? 1.0F : 1.0F - (float) (age - LINGER_MS) / FADE_MS;
		int alpha = Mth.clamp((int) (255 * fade), 0, 255);
		if (alpha < 8) {
			return;
		}
		Font font = minecraft.font;
		int wide = 0;
		for (FormattedCharSequence row : lines) {
			wide = Math.max(wide, font.width(row));
		}
		int padX = SpeechBubbles.PANEL_PAD_X, padY = SpeechBubbles.PANEL_PAD_Y, tail = SpeechBubbles.TAIL;
		int panelW = wide + padX * 2, panelH = lines.size() * font.lineHeight + padY * 2 - 1;
		int w = graphics.guiWidth(), h = graphics.guiHeight();
		int top = Math.round(h * BARS) + EDGE, bottom = h - Math.round(h * BARS) - EDGE;
		// where their head is on screen; behind you, the upper middle of the screen
		Entity them = minecraft.level.getEntity(speaker);
		int[] at = null;
		if (them != null) {
			float partial = delta.getGameTimeDeltaPartialTick(false);
			Vec3 head = them.getPosition(partial).add(0.0, them.getBbHeight() + OVER_HEAD, 0.0);
			at = HeartPopsClient.toScreen(minecraft, graphics, head);
		}
		int ax = at == null ? w / 2 : at[0], ay = at == null ? h / 3 : at[1];
		int x0 = Mth.clamp(ax - panelW / 2, EDGE, Math.max(EDGE, w - EDGE - panelW));
		int y0 = Mth.clamp(ay - tail - panelH, top, Math.max(top, bottom - panelH - tail));
		int x1 = x0 + panelW, y1 = y0 + panelH;
		int fill = alpha << 24 | SpeechBubbles.TO_YOU_BACKGROUND, rim = alpha << 24 | SpeechBubbles.PANEL_RIM;
		// the panel with its cut corners and a thin lighter rim, as words to you over a head
		graphics.fill(x0 + 1, y0, x1 - 1, y1, fill);
		graphics.fill(x0, y0 + 1, x0 + 1, y1 - 1, fill);
		graphics.fill(x1 - 1, y0 + 1, x1, y1 - 1, fill);
		graphics.fill(x0 + 1, y0, x1 - 1, y0 + 1, rim);
		graphics.fill(x0 + 1, y1 - 1, x1 - 1, y1, rim);
		graphics.fill(x0, y0 + 1, x0 + 1, y1 - 1, rim);
		graphics.fill(x1 - 1, y0 + 1, x1, y1 - 1, rim);
		if (at != null && ay >= y1 && ax > x0 + tail && ax < x1 - tail) {
			// a tail down towards them, when they're below it in view
			for (int i = 0; i < tail; i++) {
				int half = SpeechBubbles.TAIL_HALF - i;
				if (half <= 0) {
					break;
				}
				graphics.fill(ax - half, y1 + i, ax + half, y1 + i + 1, fill);
			}
		}
		int y = y0 + padY;
		int text = alpha << 24 | 0xFFFFFF;
		for (FormattedCharSequence row : lines) {
			graphics.text(font, row, x0 + padX, y, text);
			y += font.lineHeight;
		}
	}
}
