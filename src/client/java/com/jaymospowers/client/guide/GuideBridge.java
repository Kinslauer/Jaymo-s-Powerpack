package com.jaymospowers.client.guide;

import com.jaymospowers.core.Powers;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;

/**
 * The power guide as a page of Kingdoms' traveller's journal (Andy: "the guide screen should be part of the traveler
 * journal"). Kingdoms never compiles against Powers, so its journal finds these by name (its {@code PowersGuide}) and
 * calls them with plain arguments: draw the page in a box, and pass it clicks and the wheel. The page is your own power's.
 */
public final class GuideBridge {
	private static final GuidePanel PANEL = new GuidePanel(() -> Minecraft.getInstance().gui.screen());

	private GuideBridge() {
	}

	private static void follow() {
		LocalPlayer player = Minecraft.getInstance().player;
		PANEL.show(player == null ? null : Powers.of(player), player);
	}

	public static void draw(GuiGraphicsExtractor graphics, int x, int y, int w, int h, int mouseX, int mouseY) {
		follow();
		PANEL.draw(graphics, x, y, w, h, mouseX, mouseY);
	}

	public static boolean click(int mouseX, int mouseY) {
		follow();
		return PANEL.click(mouseX, mouseY);
	}

	public static boolean scroll(int mouseX, int mouseY, double amount) {
		follow();
		return PANEL.scroll(mouseX, mouseY, amount);
	}
}
