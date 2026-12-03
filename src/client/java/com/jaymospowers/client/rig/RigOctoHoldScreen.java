package com.jaymospowers.client.rig;

import com.jaymospowers.client.UiStyle;
import com.jaymospowers.rig.Rig;
import com.jaymospowers.rig.RigOctoHoldMenu;
import com.jaymospowers.rig.RigOctoTank;
import com.jaymospowers.rig.RigOctoWork;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The Octo Core's hold ({@link RigOctoHoldMenu}), drawn like the other Rig screens (a dark panel, the Rig's cyan stripe,
 * sunken slots): the tool and the weapon down the left, the blocks, the fuel with the Core's charge under it, and the
 * pressure tank's slot with its air beside it. An empty slot shows faintly what goes in it.
 */
public class RigOctoHoldScreen extends AbstractContainerScreen<RigOctoHoldMenu> {
	static final int ACCENT = 0xFF5FE6FF, TEXT = UiStyle.TEXT, DIM = UiStyle.DIM, CHARGE = 0xFF5FE6FF, CHARGE_TOP = 0xFFC8F6FF;
	/** Laid over a ghost item so it reads as a faint outline. */
	static final int GHOST_FADE = 0xA80C0C12;
	/** The charge bar: under the fuel, this wide and tall. */
	static final int BAR_X = RigOctoHoldMenu.FUEL_X, BAR_Y = RigOctoHoldMenu.FUEL_Y + 38, BAR_W = 34, BAR_H = 4;
	/** The tank's air: beside its slot, this wide, in gauge brass. */
	static final int AIR_X = RigOctoHoldMenu.TANK_X + 20, AIR_Y = RigOctoHoldMenu.TANK_Y + 6, AIR_W = 14, AIR = 0xFFD8A050, AIR_TOP = 0xFFF4D8A0;

	public RigOctoHoldScreen(RigOctoHoldMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title, RigOctoHoldMenu.WIDTH, RigOctoHoldMenu.HEIGHT);
		this.inventoryLabelY = RigOctoHoldMenu.INVENTORY_Y - 11;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		super.extractBackground(graphics, mouseX, mouseY, a);
		int x = this.leftPos, y = this.topPos;
		UiStyle.panel(graphics, x, y, this.imageWidth, this.imageHeight, ACCENT);
		UiStyle.slots(graphics, this.menu.slots, x, y);
		// what goes where (the tool and the weapon slots draw their own outlines)
		this.ghost(graphics, RigOctoWork.BLOCKS, new ItemStack(Items.COBBLESTONE));
		this.ghost(graphics, RigOctoWork.FUEL, new ItemStack(Items.COAL));
		this.ghost(graphics, RigOctoWork.TANK, new ItemStack(RigOctoTank.TANK));
		// the Core's charge
		int bx = x + BAR_X, by = y + BAR_Y;
		UiStyle.well(graphics, bx - 1, by - 1, BAR_W + 2, BAR_H + 2);
		float share = this.minecraft.player == null ? 0.0F : Rig.chargeShare(this.minecraft.player);
		int w = Math.round(BAR_W * Math.min(1.0F, share));
		if (w > 0) {
			graphics.fill(bx, by, bx + w, by + BAR_H, CHARGE);
			graphics.fill(bx, by, bx + w, by + 1, CHARGE_TOP);
		}
		// the tank's air
		int ax = x + AIR_X, ay = y + AIR_Y;
		UiStyle.well(graphics, ax - 1, ay - 1, AIR_W + 2, BAR_H + 2);
		int air = Math.round(AIR_W * RigOctoTank.pressure(this.menu.getSlot(RigOctoWork.TANK).getItem()) / (float)RigOctoTank.TANK_MAX);
		if (air > 0) {
			graphics.fill(ax, ay, ax + air, ay + BAR_H, AIR);
			graphics.fill(ax, ay, ax + air, ay + 1, AIR_TOP);
		}
	}

	private void ghost(GuiGraphicsExtractor graphics, int index, ItemStack look) {
		Slot slot = this.menu.getSlot(index);
		if (slot.hasItem()) {
			return;
		}
		int sx = this.leftPos + slot.x, sy = this.topPos + slot.y;
		graphics.fakeItem(look, sx, sy);
		graphics.fill(sx, sy, sx + 16, sy + 16, GHOST_FADE);
	}

	@Override
	protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		graphics.text(this.font, this.title, this.titleLabelX, this.titleLabelY, ACCENT);
		graphics.text(this.font, this.playerInventoryTitle, this.inventoryLabelX, this.inventoryLabelY, DIM);
		graphics.text(this.font, Component.translatable("gui.jaymospowers.rig_octo_hold.fuel"), RigOctoHoldMenu.FUEL_X, RigOctoHoldMenu.FUEL_Y - 10, DIM, false);
		if (this.minecraft.player != null) {
			Component charge = Component.translatable("gui.jaymospowers.rig_octo_hold.charge", Math.round(Rig.chargeShare(this.minecraft.player) * 100.0F));
			graphics.text(this.font, charge, BAR_X, BAR_Y + 7, TEXT, false);
		}
	}
}
