package com.jaymospowers.client.tinkering;

import com.jaymospowers.client.UiStyle;
import com.jaymospowers.ground.whittling.Whittling;
import com.jaymospowers.ground.whittling.WhittlingMenu;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * The whittling grid, laid out as the knapping grid ({@link KnappingScreen}): the stick's wood as a 3x3 of buttons (a
 * click shaves one off; the server decides), the stick on the left with the off hand's rock or flint under it, the picks
 * on the right. A panel beside it shows the pick; hover it to see which cells stay.
 */
public class WhittlingScreen extends AbstractContainerScreen<WhittlingMenu> implements TableAreas {
	private static final int GRID_X = 61, GRID_Y = 14, CELL = 18;
	private static final int RESET_X = 8, RESET_Y = 56, RESET_W = 44, RESET_H = 12;
	/** Where the off hand's carver is drawn, under the stick slot. */
	private static final int CARVER_X = 14, CARVER_Y = 14;
	private static final int TILE = 20, SIDE_GAP = 2, SIDE_PAD = 4, SIDE_TOP = 16, SIDE_W = 60;

	public WhittlingScreen(WhittlingMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title, 176, 166);
		this.inventoryLabelY = this.imageHeight - 94;
	}

	private int sideX() {
		return leftPos + imageWidth + SIDE_GAP;
	}

	private int sideHeight() {
		return SIDE_TOP + TILE + SIDE_PAD;
	}

	@Override
	public List<Rect2i> extraAreas() {
		return List.of(new Rect2i(sideX(), topPos, SIDE_W, sideHeight()));
	}

	private boolean overTile(double mouseX, double mouseY) {
		int x = sideX() + SIDE_PAD, y = topPos + SIDE_TOP;
		return mouseX >= x && mouseY >= y && mouseX < x + TILE && mouseY < y + TILE;
	}

	private int cellAt(double mouseX, double mouseY) {
		int x = (int) Math.floor((mouseX - leftPos - GRID_X) / CELL), y = (int) Math.floor((mouseY - topPos - GRID_Y) / CELL);
		return x < 0 || y < 0 || x >= Whittling.SIDE || y >= Whittling.SIDE ? -1 : y * Whittling.SIDE + x;
	}

	private boolean overReset(double mouseX, double mouseY) {
		return mouseX >= leftPos + RESET_X && mouseY >= topPos + RESET_Y && mouseX < leftPos + RESET_X + RESET_W && mouseY < topPos + RESET_Y + RESET_H;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		super.extractBackground(graphics, mouseX, mouseY, a);
		TinkerUi.panel(graphics, leftPos, topPos, imageWidth, imageHeight);
		TinkerUi.slots(graphics, menu, leftPos, topPos, WhittlingMenu.RESULT);
		TinkerUi.arrowRight(graphics, leftPos + 117, topPos + 43, 18, TinkerUi.DIM);
		// the rock or flint in the off hand, cutting
		graphics.item(minecraft.player.getOffhandItem(), leftPos + CARVER_X, topPos + CARVER_Y);

		boolean hasStick = !menu.stick().isEmpty();
		int colour = hasStick ? Whittling.WOOD : 0xFF3A3A44;
		int cellHover = hasStick ? cellAt(mouseX, mouseY) : -1;
		boolean ghost = overTile(mouseX, mouseY);
		TinkerUi.well(graphics, leftPos + GRID_X - 2, topPos + GRID_Y - 2, Whittling.SIDE * CELL + 4, Whittling.SIDE * CELL + 4);
		for (int cell = 0; cell < Whittling.CELLS; cell++) {
			int x = leftPos + GRID_X + cell % Whittling.SIDE * CELL, y = topPos + GRID_Y + cell / Whittling.SIDE * CELL;
			if (menu.woodOn(cell)) {
				graphics.fill(x + 1, y + 1, x + CELL - 1, y + CELL - 1, shade(colour, -40));
				graphics.fill(x + 1, y + 1, x + CELL - 2, y + CELL - 2, colour);
				// the grain
				graphics.fill(x + 3, y + 5, x + CELL - 4, y + 6, shade(colour, -25));
				graphics.fill(x + 4, y + 11, x + CELL - 3, y + 12, shade(colour, -25));
				if (cell == cellHover) {
					graphics.fill(x + 1, y + 1, x + CELL - 1, y + CELL - 1, 0x40FFFFFF);
				}
			}
			if (ghost && Whittling.SHAPE.charAt(cell) == '#') {
				graphics.outline(x, y, CELL, CELL, TinkerUi.ACCENT);
			}
		}

		boolean reset = hasStick && menu.wood() != Whittling.FULL;
		graphics.fill(leftPos + RESET_X, topPos + RESET_Y, leftPos + RESET_X + RESET_W, topPos + RESET_Y + RESET_H,
			reset && overReset(mouseX, mouseY) ? TinkerUi.ROW_HOVER : TinkerUi.ROW);
		graphics.centeredText(font, Component.translatable("gui.jaymospowers.knapping.start_over"), leftPos + RESET_X + RESET_W / 2, topPos + RESET_Y + 2,
			reset ? TinkerUi.ACCENT : TinkerUi.DIM);

		int sx = sideX();
		TinkerUi.panel(graphics, sx, topPos, SIDE_W, sideHeight());
		graphics.text(font, Component.translatable("gui.jaymospowers.knapping.shapes"), sx + SIDE_PAD, topPos + 5, TinkerUi.ACCENT);
		int tx = sx + SIDE_PAD, ty = topPos + SIDE_TOP;
		graphics.fill(tx, ty, tx + TILE - 1, ty + TILE - 1, ghost ? TinkerUi.ROW_HOVER : TinkerUi.ROW);
		graphics.item(Whittling.result(), tx + 1, ty + 1);
	}

	private static int shade(int argb, int by) {
		int r = Math.max(0, Math.min(255, (argb >> 16 & 255) + by)), g = Math.max(0, Math.min(255, (argb >> 8 & 255) + by)),
			b = Math.max(0, Math.min(255, (argb & 255) + by));
		return 0xFF000000 | r << 16 | g << 8 | b;
	}

	@Override
	protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		TinkerUi.labels(graphics, font, title, titleLabelX, titleLabelY, playerInventoryTitle, inventoryLabelX, inventoryLabelY);
		if (menu.stick().isEmpty()) {
			graphics.centeredText(font, Component.translatable("gui.jaymospowers.whittling.put_stick"), GRID_X + Whittling.SIDE * CELL / 2, GRID_Y + 22,
				TinkerUi.DIM);
		}
	}

	@Override
	protected void extractTooltip(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		super.extractTooltip(graphics, mouseX, mouseY);
		if (overTile(mouseX, mouseY)) {
			ItemStack made = Whittling.result();
			if (!made.isEmpty()) {
				UiStyle.tip(graphics, font, made.getHoverName(), mouseX, mouseY);
			}
		} else if (overReset(mouseX, mouseY)) {
			UiStyle.tip(graphics, font, Component.translatable("gui.jaymospowers.whittling.start_over.tip"), mouseX, mouseY);
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		int cell = menu.stick().isEmpty() ? -1 : cellAt(event.x(), event.y());
		if (cell >= 0 && menu.woodOn(cell)) {
			minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_STONECUTTER_SELECT_RECIPE, 1.2F));
			minecraft.gameMode.handleInventoryButtonClick(menu.containerId, cell);
			return true;
		}
		if (overReset(event.x(), event.y()) && !menu.stick().isEmpty() && menu.wood() != Whittling.FULL) {
			minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
			minecraft.gameMode.handleInventoryButtonClick(menu.containerId, WhittlingMenu.START_OVER);
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	protected boolean hasClickedOutside(double mouseX, double mouseY, int left, int top) {
		boolean onSide = mouseX >= sideX() && mouseX < sideX() + SIDE_W && mouseY >= topPos && mouseY < topPos + sideHeight();
		return !onSide && super.hasClickedOutside(mouseX, mouseY, left, top);
	}
}
