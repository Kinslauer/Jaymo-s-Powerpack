package com.jaymoskingdoms.client;

import com.jaymoskingdoms.CharacterNames;
import com.jaymoskingdoms.client.hud.HudStyle;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;

/**
 * While you're down (Powers' downed screen, shared as {@code jaymos:downed}), the words said around you come as subtitles
 * low in the middle, the speaker's name ahead of them (Andy's UI overhaul pick w1, 2026-12-30: "grey, heartbeat, one line,
 * their words in subtitles, nothing else"). Two lines at most, newest at the bottom, each gone when its bubble would be.
 * They still float over the speaker's head as well.
 */
public final class DownedSubtitles {
	/** How many lines show at once, and how far up from the bottom the lowest sits (over the action-bar line). */
	static final int MOST = 2, FROM_BOTTOM = 92;
	/** A line's padding across and up (gui px). */
	static final int PAD_X = 6, PAD_Y = 3;

	private record Said(Component line, long until, long since) {
	}

	private static final Deque<Said> LINES = new ArrayDeque<>();

	private DownedSubtitles() {
	}

	static void register() {
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, com.jaymoskingdoms.JaymosKingdoms.id("downed_subtitles"),
			DownedSubtitles::draw);
	}

	/** Whether the local player is down now (Powers says so); false without Powers. */
	static boolean down() {
		return FabricLoader.getInstance().getObjectShare().get("jaymos:downed") instanceof BooleanSupplier down && down.getAsBoolean();
	}

	/** {@code text} was said by entity {@code entityId}, staying up {@code lasts} ms: a subtitle too while you're down. */
	static void heard(int entityId, Component text, long lasts) {
		Minecraft minecraft = Minecraft.getInstance();
		if (!down() || minecraft.level == null || text.getString().isBlank()) {
			return;
		}
		Entity speaker = minecraft.level.getEntity(entityId);
		if (speaker == minecraft.player) {
			return;
		}
		Component line = speaker == null ? text
			: Component.translatable("hud.jaymoskingdoms.downed.said", CharacterNames.nameOf(speaker).copy().withColor(HudStyle.GOLD), text);
		long now = Util.getMillis();
		LINES.removeIf(said -> said.line().getString().equals(line.getString()));
		LINES.addLast(new Said(line, now + lasts, now));
		while (LINES.size() > MOST) {
			LINES.removeFirst();
		}
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		long now = Util.getMillis();
		LINES.removeIf(said -> said.until() <= now);
		if (LINES.isEmpty()) {
			return;
		}
		if (!down()) {
			LINES.clear();
			return;
		}
		Font font = Minecraft.getInstance().font;
		int cx = graphics.guiWidth() / 2;
		int y = graphics.guiHeight() - FROM_BOTTOM;
		Said[] lines = LINES.toArray(new Said[0]);
		for (int i = lines.length - 1; i >= 0; i--) {
			Said said = lines[i];
			float fade = Math.min(HudStyle.fade(now - said.since(), true), HudStyle.fade(said.until() - now, true));
			int w = font.width(said.line()) + PAD_X * 2, h = font.lineHeight + PAD_Y * 2 - 1;
			int top = y - h + HudStyle.slide(fade);
			graphics.fill(cx - w / 2, top, cx - w / 2 + w, top + h, HudStyle.alpha(HudStyle.PLATE_SOFT, fade));
			HudStyle.centred(graphics, font, said.line(), cx, top + PAD_Y, HudStyle.alpha(HudStyle.TEXT, fade));
			y = top - 2;
		}
	}
}
