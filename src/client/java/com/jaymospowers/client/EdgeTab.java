package com.jaymospowers.client;

import com.jaymospowers.client.packlook.DarkPanels;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * The one look for a tab on the survival inventory's left edge: its size, how far out it hangs, where the icon goes and how
 * it's drawn, so the powers tab ({@link PowerInventoryTab}) and the trash tab ({@code trashslot.mixin.TrashTabMixin}) match and
 * line up in one column.
 */
public final class EdgeTab {
	public static final int W = 26, H = 24;
	/** Out from the inventory's left edge (the last column lies over the inventory's own border), and the first tab's drop from its top. */
	public static final int OUT = 25, DOWN = 8;
	/** From one tab's top to the next one's. */
	public static final int STEP = H + 1;
	/** The 16x16 icon's place in the tab. */
	public static final int ICON_X = 6, ICON_Y = 4;

	private EdgeTab() {
	}

	/** The tab at ({@code x}, {@code y}), in the inventory's own palette and open on the right where it meets the inventory; the icon is drawn after. */
	public static void draw(GuiGraphicsExtractor graphics, int x, int y, boolean lit) {
		boolean dark = DarkPanels.dark();
		int edge = dark ? UiStyle.FRAME : 0xFF000000;
		int shade = dark ? UiStyle.WINDOW_SHADE : 0xFF555555;
		int light = dark ? UiStyle.WINDOW_LIGHT : 0xFFFFFFFF;
		int body = dark ? (lit ? UiStyle.WINDOW_WELL_LIGHT : UiStyle.WINDOW_BODY) : (lit ? 0xFFDADADA : 0xFFC6C6C6);
		graphics.fill(x, y, x + W, y + H, edge);
		graphics.fill(x + 1, y + 1, x + W, y + H - 1, shade);
		graphics.fill(x + 1, y + 1, x + W - 2, y + H - 3, light);
		graphics.fill(x + 3, y + 3, x + W, y + H - 3, body);
	}
}
