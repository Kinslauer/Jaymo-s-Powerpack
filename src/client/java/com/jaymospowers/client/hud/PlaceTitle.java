package com.jaymospowers.client.hud;

import com.jaymospowers.JaymosPowers;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/**
 * A place's name as you walk in (Andy's UI overhaul pick e1, 2026-12-30): big, top middle, in the title lettering and the
 * kit's gold, with how they take you ("Friendly", "Hostile") or what it is under it, small; it fades after
 * {@link #STAY_MS}. It takes Jaymo's Kingdoms' entering lines off the action bar ("Entering Kelhollow (Friendly)", a camp's
 * "Entering Skullmaw, Horde town (Hostile)", an illager hold's name), which used to show in gold over the hotbar.
 */
public final class PlaceTitle {
	/** How long the name stays, and how long it takes to fade out (ms). */
	static final long STAY_MS = 3000L, OUT_MS = 600L;
	/** How far down the screen the name's top sits (share of its height), and the gap between it and the line under it. */
	static final float TOP_AT = 0.12F;
	static final int GAP = 2;
	/** The lines that are a place's name: Kingdoms' realm, camp and illager hold. */
	static final String REALM = "message.jaymoskingdoms.entering", CAMP = "message.jaymoskingdoms.entering_camp",
		HOLD = "illager_names.jaymoskingdoms.entering_hold";

	private static @Nullable Component name, under;
	private static long since;

	private PlaceTitle() {
	}

	public static void init() {
		HudElementRegistry.attachElementAfter(VanillaHudElements.CHAT, JaymosPowers.id("place_title"), PlaceTitle::draw);
	}

	/** An action-bar line: true if it's a place's name, shown here instead. */
	public static boolean take(Component message) {
		Component inner = message;
		while (inner.getContents() == PlainTextContents.EMPTY && inner.getSiblings().size() == 1) {
			inner = inner.getSiblings().getFirst();
		}
		if (!(inner.getContents() instanceof TranslatableContents said)) {
			return false;
		}
		Object[] args = said.getArgs();
		String key = said.getKey();
		Component sub;
		if (key.equals(REALM) && args.length >= 2) {
			sub = part(args[1]);
		} else if (key.equals(CAMP) && args.length >= 3) {
			sub = Component.empty().append(part(args[1])).append(" · ").append(part(args[2]));
		} else if (key.equals(HOLD) && args.length >= 2) {
			sub = part(args[1]);
		} else {
			return false;
		}
		name = part(args[0]);
		under = sub;
		since = Util.getMillis();
		return true;
	}

	private static Component part(Object arg) {
		return arg instanceof Component said ? said : Component.literal(String.valueOf(arg));
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		if (name == null || minecraft.player == null) {
			return;
		}
		long age = Util.getMillis() - since;
		if (age >= STAY_MS) {
			name = null;
			return;
		}
		if (HudZones.hidden()) {
			// a film has the screen (a place's own film writes its name itself)
			return;
		}
		float fade = Math.min(HudStyle.fade(age, true), Math.min(1.0F, (STAY_MS - age) / (float)OUT_MS));
		if (fade <= 0.03F) {
			return;
		}
		Font font = minecraft.font;
		int cx = graphics.guiWidth() / 2;
		int top = Math.round(graphics.guiHeight() * TOP_AT) + HudStyle.slide(fade);
		Component title = HudStyle.title(name.copy().withStyle(s -> s.withColor((net.minecraft.network.chat.TextColor) null)));
		graphics.text(font, title, cx - font.width(title) / 2, top + HudStyle.TITLE_DROP, HudStyle.alpha(HudStyle.GOLD, fade), true);
		if (under != null) {
			graphics.text(font, under, cx - font.width(under) / 2, top + HudStyle.TITLE_H + GAP, HudStyle.alpha(HudStyle.DIM, fade), true);
		}
	}
}
