package com.jaymospowers.client.baubles;

import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.baubles.BaublesNet;
import com.jaymospowers.client.UiStyle;
import com.jaymospowers.client.mixin.ContainerScreenAccessor;
import com.jaymospowers.client.packlook.DarkPanels;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * A small button in the top right corner of the survival inventory's figure, an amulet on it: it opens the worn panel
 * beside the inventory ({@link BaublesScreen}), and puts it away again there.
 */
public final class BaublesTab extends AbstractButton {
	static final int W = 12, H = 12;
	/** In from the inventory's left edge and down from its top: the figure's box is x 26-75, y 8-78. */
	static final int RIGHT = 62, DOWN = 9;

	private final AbstractContainerScreen<?> screen;
	/** True on the bauble screen (back to the inventory), false on the inventory (to the baubles). */
	private final boolean back;

	private BaublesTab(AbstractContainerScreen<?> screen, boolean back) {
		super(0, 0, W, H, Component.translatable(back ? "container.inventory" : "container.jaymospowers.baubles"));
		this.screen = screen;
		this.back = back;
		setTooltip(Tooltip.create(getMessage()));
	}

	static void init() {
		ScreenEvents.AFTER_INIT.register((minecraft, screen, width, height) -> {
			if (screen instanceof InventoryScreen inventory) {
				add(inventory, false);
			}
		});
	}

	/** Puts the tab on {@code screen}. */
	static void add(AbstractContainerScreen<?> screen, boolean back) {
		BaublesTab tab = new BaublesTab(screen, back);
		tab.place();
		Screens.getWidgets(screen).add(tab);
		ScreenEvents.beforeExtract(screen).register((s, graphics, mouseX, mouseY, delta) -> tab.place());
	}

	void place() {
		ContainerScreenAccessor at = (ContainerScreenAccessor)this.screen;
		setPosition(at.jaymospowers$leftPos() + RIGHT, at.jaymospowers$topPos() + DOWN);
	}

	@Override
	public void onPress(InputWithModifiers input) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null) {
			return;
		}
		if (this.back) {
			// straight from one to the other, so the mouse stays where it is
			minecraft.player.connection.send(new net.minecraft.network.protocol.game.ServerboundContainerClosePacket(minecraft.player.containerMenu.containerId));
			minecraft.player.containerMenu = minecraft.player.inventoryMenu;
			minecraft.gui.setScreen(new InventoryScreen(minecraft.player));
		} else if (ClientPlayNetworking.canSend(BaublesNet.Open.TYPE)) {
			ClientPlayNetworking.send(new BaublesNet.Open());
		}
	}

	@Override
	protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		int x = getX(), y = getY();
		boolean dark = DarkPanels.dark();
		int border = dark ? (this.back || isHoveredOrFocused() ? UiStyle.FRAME : UiStyle.WINDOW_EDGE) : 0xFF373737;
		int face = dark
			? (isHoveredOrFocused() ? UiStyle.WINDOW_WELL_LIGHT : this.back ? 0xFF5A4820 : UiStyle.WINDOW_BODY)
			: (isHoveredOrFocused() ? 0xFFFFFFFF : this.back ? 0xFFE0B84C : 0xFFC6C6C6);
		// lit gold while the panel is open
		graphics.fill(x, y, x + W, y + H, border);
		graphics.fill(x + 1, y + 1, x + W - 1, y + H - 1, face);
		graphics.pose().pushMatrix();
		graphics.pose().translate(x + 2.0F, y + 2.0F);
		graphics.pose().scale(0.5F, 0.5F);
		graphics.item(new ItemStack(Baubles.HEARTSTONE_AMULET), 0, 0);
		graphics.pose().popMatrix();
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
