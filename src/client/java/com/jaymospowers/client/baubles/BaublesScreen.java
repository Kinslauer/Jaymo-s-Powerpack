package com.jaymospowers.client.baubles;

import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.baubles.BaublesMenu;
import com.jaymospowers.baubles.Bonds;
import com.jaymospowers.baubles.WornWing;
import com.jaymospowers.client.PowerScreen;
import com.jaymospowers.client.UiStyle;
import com.jaymospowers.client.packlook.DarkPanels;
import com.jaymospowers.client.tinkering.TableAreas;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * The worn panel (Andy, from a clip of an accessories panel): the survival inventory just as it is, with a narrow
 * two-column panel beside it. Tabs standing on top of the panel swap it between the baubles and Kingdoms' harness
 * ({@link WornWing}) without leaving the inventory; a little square at each slot's corner hides what is worn there from
 * view; the button in the figure's corner puts the panel away ({@link BaublesTab}). An empty slot shows faintly what
 * goes there, and says so under the mouse.
 */
public class BaublesScreen extends AbstractContainerScreen<BaublesMenu> implements TableAreas {
	static final int PANEL = 0xFFC6C6C6, LIGHT = 0xFFFFFFFF, SHADE = 0xFF555555, EDGE = 0xFF000000, WELL = 0xFF8B8B8B, WELL_DARK = 0xFF373737,
		LABEL = 0xFF404040;
	/** Laid over a picture in an empty slot so it reads as faint; a letter in one; a tab that isn't the open one; a hidden slot's square. */
	static final int GHOST_FADE = 0xB08B8B8B, HINT = 0xFF6A6A6A, TAB_BACK = 0xFF8B8B8B, HIDDEN = 0xFF8B2020;
	/** The panel: its left edge and width; round its slots; a tab's size; a slot's square; the bonds button. */
	static final int LEFT = BaublesMenu.PANEL_X - 8, WIDTH = 50, RIM = 7, TAB_W = 24, TAB_H = 22, EYE = 5, BONDS_H = 14;
	/** The figure's box. */
	static final int BOX_X0 = 26, BOX_Y0 = 8, BOX_X1 = 75, BOX_Y1 = 78;

	/** The tab last open, so the panel comes back to it. */
	private static int lastTab;

	private float xMouse, yMouse;
	private Button bonds;

	public BaublesScreen(BaublesMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title, 176, 166);
		// (opened on the wing by its own key)
		if (menu.wing > 0 && title.equals(WornWing.title.get())) {
			lastTab = 1;
		}
		menu.tab = menu.wing > 0 ? lastTab : 0;
	}

	@Override
	protected void init() {
		super.init();
		BaublesTab.add(this, true);
		// the bonds: how many things you are bonded to, and a way to let one go
		int used = this.minecraft.player != null ? Bonds.bonds(this.minecraft.player).size() : 0;
		this.bonds = this.addRenderableWidget(Button.builder(Component.literal(used + "/" + Bonds.MOST),
			b -> this.minecraft.gui.setScreen(new BondsScreen()))
			.bounds(this.leftPos + LEFT + RIM, this.topPos + RIM + rows(0) * BaublesMenu.STEP + 1, WIDTH - RIM * 2, BONDS_H).build());
		this.bonds.setTooltip(Tooltip.create(Component.translatable("screen.jaymospowers.bonds.button", used, Bonds.MOST)));
		this.bonds.visible = this.menu.tab == 0;
	}

	private int rows(int tab) {
		return (this.menu.size(tab) + BaublesMenu.COLUMNS - 1) / BaublesMenu.COLUMNS;
	}

	private int panelHeight() {
		return RIM * 2 + rows(this.menu.tab) * BaublesMenu.STEP + (this.menu.tab == 0 ? BONDS_H + 2 : 0);
	}

	private int tabs() {
		return this.menu.wing > 0 ? 2 : 1;
	}

	/** Over tab {@code i}'s stub on top of the panel. */
	private boolean overTab(int i, double x, double y) {
		int left = this.leftPos + LEFT + i * (TAB_W + 2);
		return x >= left && x < left + TAB_W && y >= this.topPos - TAB_H && y < this.topPos;
	}

	/** The slot of the open tab whose square is under the mouse (its menu index), or -1. */
	private int eyeAt(double x, double y) {
		int first = this.menu.first(this.menu.tab);
		for (int i = 0; i < this.menu.size(this.menu.tab); i++) {
			Slot slot = this.menu.getSlot(first + i);
			if (!slot.isActive()) {
				continue;
			}
			int ex = this.leftPos + eyeX(slot), ey = this.topPos + eyeY(slot);
			if (x >= ex && x < ex + EYE && y >= ey && y < ey + EYE) {
				return first + i;
			}
		}
		return -1;
	}

	/** Keep the toggle inside its own 18-pixel well so it cannot take a neighbouring slot's click. */
	private static int eyeX(Slot slot) {
		return slot.x + 17 - EYE;
	}

	private static int eyeY(Slot slot) {
		return slot.y - 1;
	}

	private boolean hidden(int index) {
		return this.minecraft.player != null && (index < Baubles.SIZE ? Baubles.hidden(this.minecraft.player, index)
			: WornWing.hidden.test(this.minecraft.player, index - Baubles.SIZE));
	}

	private Component name(int index) {
		return index < Baubles.SIZE ? Component.translatable("bauble.jaymospowers.slot." + Baubles.SLOTS[index].id)
			: WornWing.name.apply(index - Baubles.SIZE);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
		if (event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) {
			for (int i = 0; i < tabs(); i++) {
				if (overTab(i, event.x(), event.y())) {
					this.menu.tab = lastTab = i;
					this.bonds.visible = i == 0;
					click();
					return true;
				}
			}
			int eye = eyeAt(event.x(), event.y());
			if (eye >= 0 && this.menu.getCarried().isEmpty()) {
				this.minecraft.gameMode.handleInventoryButtonClick(this.menu.containerId, eye);
				click();
				return true;
			}
		}
		return super.mouseClicked(event, doubled);
	}

	private void click() {
		this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
	}

	/** The panel and its tabs are part of the inventory: letting go of an item over them doesn't throw it. */
	@Override
	protected boolean hasClickedOutside(double x, double y, int left, int top) {
		boolean panel = x >= left + LEFT && x < left && y >= top && y < top + panelHeight();
		boolean stubs = x >= left + LEFT && x < left + LEFT + tabs() * (TAB_W + 2) && y >= top - TAB_H && y < top;
		return !panel && !stubs && super.hasClickedOutside(x, y, left, top);
	}

	/** (for JEI: its lists go around the panel) */
	@Override
	public List<Rect2i> extraAreas() {
		return List.of(new Rect2i(this.leftPos + LEFT, this.topPos - TAB_H, WIDTH + 2, TAB_H + panelHeight()));
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		this.xMouse = mouseX;
		this.yMouse = mouseY;
		super.extractRenderState(graphics, mouseX, mouseY, a);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		super.extractBackground(graphics, mouseX, mouseY, a);
		int x = this.leftPos, y = this.topPos;
		boolean dark = DarkPanels.dark();
		int panel = dark ? UiStyle.WINDOW_BODY : PANEL;
		int light = dark ? UiStyle.WINDOW_LIGHT : LIGHT;
		int shade = dark ? UiStyle.WINDOW_SHADE : SHADE;
		int edge = dark ? UiStyle.FRAME : EDGE;
		int well = dark ? UiStyle.WINDOW_CANVAS : WELL;
		int wellDark = dark ? UiStyle.WINDOW_EDGE : WELL_DARK;
		int ghostFade = dark ? 0xB01E1E22 : GHOST_FADE;
		int hint = dark ? UiStyle.DIM : HINT;
		int tabBack = dark ? PowerScreen.COLOR_TAB : TAB_BACK;
		graphics.blit(RenderPipelines.GUI_TEXTURED, INVENTORY_LOCATION, x, y, 0.0F, 0.0F, this.imageWidth, this.imageHeight, 256, 256);
		if (dark) {
			UiStyle.frame(graphics, x, y, this.imageWidth, this.imageHeight, UiStyle.GOLD);
		}
		for (int i = 0; i < tabs(); i++) {
			boolean open = this.menu.tab == i;
			bevel(graphics, x + LEFT + i * (TAB_W + 2), y - TAB_H, TAB_W, TAB_H + 3, open || overTab(i, mouseX, mouseY) ? panel : tabBack, edge, light, shade);
		}
		bevel(graphics, x + LEFT, y, WIDTH, panelHeight(), panel, edge, light, shade);
		for (int i = 0; i < tabs(); i++) {
			int tx = x + LEFT + i * (TAB_W + 2);
			if (this.menu.tab == i) {
				// the open tab runs into the panel
				graphics.fill(tx + 3, y, tx + TAB_W - 3, y + 3, panel);
			}
			graphics.item(i == 0 ? new ItemStack(Baubles.HEARTSTONE_AMULET) : WornWing.icon.get(), tx + (TAB_W - 16) / 2, y - TAB_H + 4);
		}
		int first = this.menu.first(this.menu.tab);
		for (int i = 0; i < this.menu.size(this.menu.tab); i++) {
			Slot slot = this.menu.getSlot(first + i);
			if (!slot.isActive()) {
				continue;
			}
			int sx = x + slot.x, sy = y + slot.y;
			graphics.fill(sx - 1, sy - 1, sx + 17, sy + 17, light);
			graphics.fill(sx - 1, sy - 1, sx + 16, sy + 16, wellDark);
			graphics.fill(sx, sy, sx + 16, sy + 16, well);
			if (slot.hasItem()) {
				continue;
			}
			if (this.menu.tab == 0) {
				graphics.fakeItem(new ItemStack(Baubles.picture(Baubles.SLOTS[i])), sx, sy);
				graphics.fill(sx, sy, sx + 16, sy + 16, ghostFade);
			} else {
				String name = name(first + i).getString();
				if (!name.isEmpty()) {
					graphics.text(this.font, name.substring(0, 1), sx + 5, sy + 4, hint, false);
				}
			}
		}
		if (this.minecraft.player != null) {
			InventoryScreen.extractEntityInInventoryFollowsMouse(graphics, x + BOX_X0, y + BOX_Y0, x + BOX_X1, y + BOX_Y1, 30, 0.0625F,
				this.xMouse, this.yMouse, this.minecraft.player);
		}
	}

	/** A bevelled panel: outer rim, light top-left bevel and shaded bottom-right bevel. */
	private static void bevel(GuiGraphicsExtractor graphics, int x, int y, int w, int h, int face, int edge, int light, int shade) {
		graphics.fill(x + 1, y, x + w - 1, y + h, edge);
		graphics.fill(x, y + 1, x + w, y + h - 1, edge);
		graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, face);
		graphics.fill(x + 1, y + 1, x + w - 3, y + 3, light);
		graphics.fill(x + 1, y + 1, x + 3, y + h - 3, light);
		graphics.fill(x + 3, y + h - 3, x + w - 1, y + h - 1, shade);
		graphics.fill(x + w - 3, y + 3, x + w - 1, y + h - 1, shade);
		graphics.fill(x + 3, y + 3, x + w - 3, y + h - 3, face);
	}

	/** The crafting label, and each slot's square (drawn from the inventory's corner). */
	@Override
	protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		graphics.text(this.font, Component.translatable("container.crafting"), 97, 6, LABEL, false);
		boolean dark = DarkPanels.dark();
		int eyeEdge = dark ? UiStyle.WINDOW_EDGE : WELL_DARK;
		int eyeShown = dark ? UiStyle.WINDOW_LIGHT : LIGHT;
		int first = this.menu.first(this.menu.tab);
		for (int i = 0; i < this.menu.size(this.menu.tab); i++) {
			Slot slot = this.menu.getSlot(first + i);
			if (!slot.isActive()) {
				continue;
			}
			int ex = eyeX(slot), ey = eyeY(slot);
			graphics.fill(ex, ey, ex + EYE, ey + EYE, eyeEdge);
			graphics.fill(ex + 1, ey + 1, ex + EYE - 1, ey + EYE - 1, hidden(first + i) ? HIDDEN : eyeShown);
		}
	}

	@Override
	protected void extractTooltip(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		for (int i = 0; i < tabs(); i++) {
			if (overTab(i, mouseX, mouseY)) {
				graphics.setTooltipForNextFrame(this.font, i == 0 ? Component.translatable("container.jaymospowers.baubles") : WornWing.title.get(), mouseX, mouseY);
				return;
			}
		}
		boolean free = this.menu.getCarried().isEmpty();
		int eye = eyeAt(mouseX, mouseY);
		if (eye >= 0 && free) {
			graphics.setTooltipForNextFrame(this.font, Component.translatable(hidden(eye) ? "button.jaymospowers.armor.show"
				: "button.jaymospowers.armor.hide", name(eye)), mouseX, mouseY);
			return;
		}
		super.extractTooltip(graphics, mouseX, mouseY);
		Slot slot = this.hoveredSlot;
		if (slot != null && !slot.hasItem() && slot.index < Baubles.SIZE + this.menu.wing) {
			// (with something in hand too, as you look for where it goes)
			graphics.setTooltipForNextFrame(this.font, name(slot.index), mouseX, mouseY);
		}
	}
}
