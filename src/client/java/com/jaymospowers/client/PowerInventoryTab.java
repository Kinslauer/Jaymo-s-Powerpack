package com.jaymospowers.client;

import com.jaymospowers.api.Power;
import com.jaymospowers.client.level.LevelPages;
import com.jaymospowers.client.level.LevelScreen;
import com.jaymospowers.client.mixin.ContainerScreenAccessor;
import com.jaymospowers.core.Powers;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * (0.15.147) A tab on the survival inventory's left edge, with your power's icon (a bottle o' enchanting for a class with no
 * power): it opens the leveling window ({@link com.jaymospowers.client.level.LevelScreen}). It hides while the recipe book is open (the book sits where it would be).
 */
public final class PowerInventoryTab extends AbstractButton {
	/**
	 * Down from the top with Trash Slot installed: its slot starts on this edge beside the helmet (Kitchen's
	 * {@code TrashSlotSpot}, Andy 2026-12-10), drawn as the first tab of the column, so this one is the second.
	 */
	static final int DOWN_UNDER_TRASH = EdgeTab.DOWN + EdgeTab.STEP;
	private static final boolean TRASH_SLOT = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("trashslot");
	/** The survival inventory's width: when it isn't centred, the recipe book has pushed it over. */
	private static final int INVENTORY_W = 176;

	private final InventoryScreen screen;

	private PowerInventoryTab(InventoryScreen screen) {
		super(0, 0, EdgeTab.W, EdgeTab.H, Component.translatable("menu.jaymospowers.tab.leveling"));
		this.screen = screen;
		setTooltip(Tooltip.create(Component.translatable("screen.jaymospowers.inventory_tab")));
	}

	static void init() {
		ScreenEvents.AFTER_INIT.register((minecraft, screen, width, height) -> {
			if (screen instanceof InventoryScreen inventory && minecraft.player != null && LevelPages.any()) {
				PowerInventoryTab tab = new PowerInventoryTab(inventory);
				tab.place();
				Screens.getWidgets(screen).add(tab);
				ScreenEvents.beforeExtract(screen).register((s, graphics, mouseX, mouseY, delta) -> tab.place());
			}
		});
	}

	void place() {
		ContainerScreenAccessor at = (ContainerScreenAccessor)this.screen;
		this.visible = at.jaymospowers$leftPos() == (this.screen.width - INVENTORY_W) / 2;
		// (under Icy's horse tab while you sit a tame horse, IcyRiderTab)
		setPosition(at.jaymospowers$leftPos() - EdgeTab.OUT, at.jaymospowers$topPos() + (TRASH_SLOT ? DOWN_UNDER_TRASH : EdgeTab.DOWN) + IcyRiderTab.shift(this.screen));
	}

	@Override
	public void onPress(InputWithModifiers input) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player != null) {
			minecraft.gui.setScreen(new LevelScreen());
		}
	}

	@Override
	protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		int x = getX(), y = getY();
		EdgeTab.draw(graphics, x, y, isHoveredOrFocused());
		Minecraft minecraft = Minecraft.getInstance();
		Power power = minecraft.player == null ? null : Powers.of(minecraft.player);
		graphics.item(power == null ? new ItemStack(Items.EXPERIENCE_BOTTLE) : power.icon(), x + EdgeTab.ICON_X, y + EdgeTab.ICON_Y);
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
