package com.jaymospowers.client.hud;

import com.jaymospowers.JaymosPowers;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * What you look at, in HUD-less play (Andy's UI overhaul pick l2, 2026-12-30): one word under the crosshair after half a
 * second on the same thing ("Corpse", "Unknown"), the name Jade would head its panel with; Jade's whole panel only while
 * Glance is held. Never in a fight (pick v2) or in combat mode, where only the lock's marks are by the crosshair. Jade
 * hands over what it would show through {@code compat.JadeOnHails}.
 */
public final class LookWord {
	/** How long you look at one thing before its word shows (ms). */
	static final long LOOK_MS = 500L;
	/** Jade stopped offering it this long ago: you've looked away (ms). */
	static final long GONE_MS = 150L;
	/** Its row under the crosshair. */
	static final int ROW = 1;
	private static final String PIECE = "jaymospowers:look_word";

	private static @Nullable Object target;
	private static Component name = Component.empty();
	private static long since, lastSeen;

	private LookWord() {
	}

	public static void init() {
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, JaymosPowers.id("look_word"), LookWord::draw);
	}

	/**
	 * Jade is about to draw its panel for {@code seen}, headed {@code title}. True keeps the panel away (HUD-less play
	 * without Glance): this word stands in for it.
	 */
	public static boolean jade(@Nullable Object seen, String title) {
		long now = System.currentTimeMillis();
		if (seen == null || !seen.equals(target) || now - lastSeen > GONE_MS) {
			since = now;
		}
		target = seen;
		name = Component.literal(title);
		lastSeen = now;
		// (while you're down nothing but the downed screen: no panel, pick w1)
		return HudZones.hidden() || Glance.hudless() && Glance.fade() <= 0.0F;
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		long now = System.currentTimeMillis();
		if (target == null || now - lastSeen > GONE_MS || now - since < LOOK_MS || !Glance.hudless() || Glance.fade() > 0.0F
			|| MessageLine.fighting() || com.jaymospowers.client.fight.FightModeClient.active() || name.getString().isBlank()) {
			return;
		}
		float fade = HudStyle.fade(now - since - LOOK_MS, true);
		Font font = minecraft.font;
		int w = font.width(name), h = 9;
		int[] at = HudZones.place(HudZones.BELOW, PIECE, ROW, w, h);
		if (at == null) {
			return;
		}
		HudStyle.text(graphics, font, name, at[0], at[1] + HudStyle.slide(fade), HudStyle.alpha(HudStyle.TEXT, fade));
	}
}
