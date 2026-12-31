package com.jaymoskitchen.pw.client.fishing;

import com.jaymoskitchen.pw.client.UiStyle;
import com.jaymoskitchen.pw.fishing.FishTackle;
import com.jaymoskitchen.pw.fishing.Tackle;
import com.jaymoskitchen.pw.fishing.TackleBox;
import com.jaymoskitchen.pw.fishing.TackleBoxMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The open tackle box: the rod you fish with at the top, with what's on it in a row beside it (a bare place shows a faint
 * example of what goes there), and the box's two trays under it.
 */
public class TackleBoxScreen extends AbstractContainerScreen<TackleBoxMenu> {
	private static final int ACCENT = 0xFF4F8FC0;
	/** Laid over a ghost item so it reads as a faint outline. */
	private static final int GHOST_FADE = 0xA80C0C12;
	private static final int ROD_X = 26;

	public TackleBoxScreen(TackleBoxMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title, 176, TackleBoxMenu.INVENTORY_Y + 82);
		this.inventoryLabelY = TackleBoxMenu.INVENTORY_Y - 11;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		super.extractBackground(graphics, mouseX, mouseY, a);
		int x = this.leftPos, y = this.topPos;
		UiStyle.panel(graphics, x, y, this.imageWidth, this.imageHeight, ACCENT);
		UiStyle.slots(graphics, this.menu.slots, x, y);
		ItemStack rod = this.minecraft.player == null ? ItemStack.EMPTY : TackleBox.rod(this.minecraft.player);
		if (rod.isEmpty()) {
			graphics.text(this.font, Component.translatable("gui.jaymoskitchen.tackle_box.no_rod"), x + 8, y + TackleBoxMenu.ON_ROD_Y + 4, UiStyle.HINT);
			return;
		}
		graphics.fakeItem(rod, x + ROD_X, y + TackleBoxMenu.ON_ROD_Y);
		graphics.fill(x + ROD_X + 21, y + TackleBoxMenu.ON_ROD_Y + 7, x + TackleBoxMenu.ON_ROD_X[0] - 5, y + TackleBoxMenu.ON_ROD_Y + 9, UiStyle.WELL_EDGE);
		ItemStack[] ghosts = {new ItemStack(Tackle.EARTHWORM), new ItemStack(FishTackle.BARBED_HOOK), new ItemStack(FishTackle.BRAIDED_LINE),
			new ItemStack(Items.DYE.pick(DyeColor.RED))};
		for (int i = 0; i < ghosts.length; i++) {
			if (!this.menu.getSlot(i).hasItem()) {
				int sx = x + this.menu.getSlot(i).x, sy = y + this.menu.getSlot(i).y;
				graphics.fakeItem(ghosts[i], sx, sy);
				graphics.fill(sx, sy, sx + 16, sy + 16, GHOST_FADE);
			}
		}
	}

	@Override
	protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		com.jaymoskitchen.client.KitchenUi.title(graphics, this.font, this.title, this.titleLabelX, this.titleLabelY, this.imageWidth - 16, ACCENT);
		graphics.text(this.font, this.playerInventoryTitle, this.inventoryLabelX, this.inventoryLabelY, UiStyle.DIM);
	}
}
