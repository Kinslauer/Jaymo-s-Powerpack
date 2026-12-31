package com.jaymoskingdoms.client;

import com.jaymoskingdoms.PocketSearchMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/**
 * Searching someone downed or tied ({@link PocketSearchMenu}), in the panel Kingdoms' screens share: their belt and pockets
 * in two rows, your inventory below. Andy (2026-12-09: "like tarkov or arc raiders"): a pocket still to be searched is a dark
 * slot with a faint mark; the one being searched fills from the bottom, a light running round its edge.
 */
public class PocketSearchScreen extends AbstractContainerScreen<PocketSearchMenu> {
	private static final int WIDTH = 176, HEIGHT = 150;
	private static final int COVER = 0xC0101014, COVER_MARK = 0xFF4A4F5A, SEARCH_FILL = (com.jaymoskingdoms.client.Ui.GOLD & 0xFFFFFF | 0x60000000), SPINNER_LIT = com.jaymoskingdoms.client.Ui.GOLD;
	/** The light's places round a slot's edge. */
	private static final int[][] RING = {{0, 0}, {5, 0}, {10, 0}, {15, 0}, {15, 5}, {15, 10}, {15, 15}, {10, 15}, {5, 15}, {0, 15}, {0, 10}, {0, 5}};

	public PocketSearchScreen(PocketSearchMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title, WIDTH, HEIGHT);
		this.inventoryLabelY = PocketSearchMenu.INVENTORY_Y - 11;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		super.extractBackground(graphics, mouseX, mouseY, a);
		int x = this.leftPos, y = this.topPos;
		Ui.panel(graphics, x, y, WIDTH, HEIGHT, Ui.GOLD);
		Ui.slots(graphics, this.menu.slots, x, y);
		long ms = Util.getMillis();
		for (int i = 0; i < PocketSearchMenu.SIZE && i < this.menu.slots.size(); i++) {
			if (this.menu.turnedUp(i)) {
				continue;
			}
			Slot slot = this.menu.slots.get(i);
			int sx = x + slot.x, sy = y + slot.y;
			Ui.well(graphics, sx - 1, sy - 1, 18, 18);
			graphics.fill(sx, sy, sx + 16, sy + 16, COVER);
			if (this.menu.searchingNow(i)) {
				int h = Math.round(16 * this.menu.searchProgress());
				graphics.fill(sx, sy + 16 - h, sx + 16, sy + 16, SEARCH_FILL);
				int lit = (int) (ms / 50L % RING.length);
				for (int k = 0; k < RING.length; k++) {
					int d = Math.floorMod(lit - k, RING.length);
					if (d < 3) {
						int alpha = Math.round(255 * (1.0F - d / 3.0F));
						graphics.fill(sx + RING[k][0], sy + RING[k][1], sx + RING[k][0] + 1, sy + RING[k][1] + 1, alpha << 24 | SPINNER_LIT & 0xFFFFFF);
					}
				}
			} else {
				graphics.text(this.font, Component.literal("?"), sx + 5, sy + 4, COVER_MARK);
			}
		}
	}

	@Override
	protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		Ui.line(graphics, this.font, this.title, this.titleLabelX, this.titleLabelY, this.imageWidth - this.titleLabelX * 2, Ui.GOLD);
		graphics.text(this.font, this.playerInventoryTitle, this.inventoryLabelX, this.inventoryLabelY, Ui.DIM);
	}
}
