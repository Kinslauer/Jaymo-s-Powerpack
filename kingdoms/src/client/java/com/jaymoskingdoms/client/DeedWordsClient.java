package com.jaymoskingdoms.client;

import com.jaymoskingdoms.DeedWords;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Weighs;
import com.jaymoskingdoms.client.hud.HudStyle;
import com.jaymoskingdoms.client.hud.HudZones;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

/**
 * The client half of {@link DeedWords}: the line at the top in the middle, on a soft plate with a thin rule under it in the
 * colour of what you did, a few seconds and gone. It waits for a talk to end (the HUD is off in one).
 */
final class DeedWordsClient {
	private static final String PIECE = "jaymoskingdoms:deed_words";
	private static final int ROW = 8, PAD_X = 6, HIGH = 15;
	/** Milliseconds: coming in, staying, going out; and the longest it waits for a talk to end. */
	private static final long IN = 250L, STAY = 3600L, OUT = 700L, WAIT = 60000L;

	private static Component words = Component.empty();
	private static int way;
	/** When it came, and when it was first drawn (0: not yet). */
	private static long came, shown;

	private DeedWordsClient() {
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(DeedWords.Show.TYPE, (payload, context) -> {
			words = payload.words();
			way = payload.way();
			came = Util.getMillis();
			shown = 0L;
		});
		// (not after the hotbar: Auto HUD slides whatever hangs on that along with it, here off the top of the screen)
		HudElementRegistry.attachElementAfter(VanillaHudElements.CHAT, JaymosKingdoms.id("deed_words"), DeedWordsClient::draw);
	}

	private static void draw(GuiGraphicsExtractor g, DeltaTracker delta) {
		if (came == 0L) {
			HudZones.rest(HudZones.TOP, PIECE, ROW, 150, HIGH);
			return;
		}
		Minecraft client = Minecraft.getInstance();
		long now = Util.getMillis();
		Font font = client.font;
		int wide = font.width(words) + PAD_X * 2;
		if (now - came > WAIT && shown == 0L || shown != 0L && now - shown > IN + STAY + OUT) {
			came = 0L;
			return;
		}
		if (client.gui.screen() != null && shown == 0L) {
			return;
		}
		int[] at = HudZones.place(HudZones.TOP, PIECE, ROW, wide, HIGH);
		if (at == null) {
			return;
		}
		if (shown == 0L) {
			shown = now;
		}
		long t = now - shown;
		float seen = t < IN ? t / (float)IN : t < IN + STAY ? 1.0F : Math.max(0.0F, 1.0F - (t - IN - STAY) / (float)OUT);
		if (seen < 0.05F) {
			return;
		}
		int colour = 0xFF000000 | (way < 0 ? Weighs.CRUEL : Weighs.KIND);
		g.fill(at[0], at[1], at[0] + wide, at[1] + HIGH - 1, Ui.fade(HudStyle.PLATE_SOFT, seen));
		g.fill(at[0], at[1] + HIGH - 1, at[0] + wide, at[1] + HIGH, Ui.fade(colour, seen));
		g.text(font, words, at[0] + PAD_X, at[1] + 3, Ui.fade(Ui.mix(colour, HudStyle.TEXT, 0.55F), seen), true);
	}
}
