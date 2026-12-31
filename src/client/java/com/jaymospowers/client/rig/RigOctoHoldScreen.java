package com.jaymospowers.client.rig;

import com.jaymospowers.client.UiStyle;
import com.jaymospowers.rig.Rig;
import com.jaymospowers.rig.RigOctoHoldMenu;
import com.jaymospowers.rig.RigOctoTank;
import com.jaymospowers.rig.RigNet;
import com.jaymospowers.rig.RigOcto;
import com.jaymospowers.rig.RigOctoWork;
import com.jaymospowers.rig.SteamHarness;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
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
 * <p>A steam work harness's hold ({@link SteamHarness}) is drawn in boiler brass: no weapon, no tank, its steam under the
 * fuel, and under the blocks a row of tiles that work it, since it has no Rig menu of its own: the arms out or away,
 * then the five build shapes (a click picks one; the lit one is set).
 */
public class RigOctoHoldScreen extends AbstractContainerScreen<RigOctoHoldMenu> {
	static final int ACCENT = 0xFF5FE6FF, TEXT = UiStyle.TEXT, DIM = UiStyle.DIM, CHARGE = 0xFF5FE6FF, CHARGE_TOP = 0xFFC8F6FF;
	/** Laid over a ghost item so it reads as a faint outline. */
	static final int GHOST_FADE = 0xA80C0C12;
	/** The charge bar: under the fuel, this wide and tall. */
	static final int BAR_X = RigOctoHoldMenu.FUEL_X, BAR_Y = RigOctoHoldMenu.FUEL_Y + 38, BAR_W = 34, BAR_H = 4;
	/** The tank's air: beside its slot, this wide, in gauge brass. */
	static final int AIR_X = RigOctoHoldMenu.TANK_X + 20, AIR_Y = RigOctoHoldMenu.TANK_Y + 6, AIR_W = 14, AIR = 0xFFD8A050, AIR_TOP = 0xFFF4D8A0;

	/** The harness's brass, and its steam's gauge. */
	static final int BRASS = 0xFFD8A050, STEAM = 0xFFE8E0D0, STEAM_TOP = 0xFFFFFFFF;
	/** The harness's tiles: under the blocks, this far apart. The first is the arms' switch, then the shapes in Rig menu order. */
	static final int TILES_X = RigOctoHoldMenu.BLOCKS_X - 30, TILES_Y = RigOctoHoldMenu.BLOCKS_Y + 56, TILE = 18;
	private static final int[] TILE_ACTIONS = {RigOcto.WORK, RigOcto.PLANE_ENTRY, RigOcto.HOLLOW_PLANE_ENTRY, RigOcto.CIRCLE_ENTRY, RigOcto.RING_ENTRY,
		RigOcto.STAIRS_ENTRY};
	private static final ItemStack[] TILE_ICONS = {new ItemStack(Items.PISTON), new ItemStack(Items.STONE_BRICKS), new ItemStack(Items.IRON_BARS),
		new ItemStack(Items.SMOOTH_STONE), new ItemStack(Items.STONE_BRICK_WALL), new ItemStack(Items.STONE_BRICK_STAIRS)};
	private static final String[] TILE_NAMES = {"octo_work", "octo_plane", "octo_hollow_plane", "octo_circle", "octo_ring", "octo_stairs"};

	public RigOctoHoldScreen(RigOctoHoldMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title, RigOctoHoldMenu.WIDTH, RigOctoHoldMenu.HEIGHT);
		this.inventoryLabelY = RigOctoHoldMenu.INVENTORY_Y - 11;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		super.extractBackground(graphics, mouseX, mouseY, a);
		int x = this.leftPos, y = this.topPos;
		if (this.menu.harness()) {
			this.harnessBackground(graphics, x, y, mouseX, mouseY);
			return;
		}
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

	/** A steam harness's: the brass panel, its slots, its steam, and its tiles. */
	private void harnessBackground(GuiGraphicsExtractor graphics, int x, int y, int mouseX, int mouseY) {
		UiStyle.panel(graphics, x, y, this.imageWidth, this.imageHeight, BRASS);
		UiStyle.slots(graphics, this.menu.slots, x, y);
		this.ghost(graphics, RigOctoWork.BLOCKS, new ItemStack(Items.COBBLESTONE));
		this.ghost(graphics, RigOctoWork.FUEL, new ItemStack(Items.COAL));
		int bx = x + BAR_X, by = y + BAR_Y;
		UiStyle.well(graphics, bx - 1, by - 1, BAR_W + 2, BAR_H + 2);
		int w = this.minecraft.player == null ? 0 : Math.round(BAR_W * SteamHarness.steamShare(this.minecraft.player));
		if (w > 0) {
			graphics.fill(bx, by, bx + w, by + BAR_H, STEAM);
			graphics.fill(bx, by, bx + w, by + 1, STEAM_TOP);
		}
		for (int k = 0; k < TILE_ACTIONS.length; k++) {
			int tx = x + TILES_X + k * TILE, ty = y + TILES_Y;
			boolean hover = this.tile(mouseX, mouseY) == k;
			UiStyle.well(graphics, tx - 1, ty - 1, TILE, TILE);
			if (hover) {
				graphics.fill(tx, ty, tx + 16, ty + 16, 0x40FFFFFF);
			}
			graphics.item(TILE_ICONS[k], tx, ty);
			if (this.on(k)) {
				graphics.fill(tx, ty + 14, tx + 16, ty + 16, BRASS);
			}
		}
	}

	/** Whether tile {@code k} is lit: the arms out, or that shape set. */
	private boolean on(int k) {
		if (this.minecraft.player == null) {
			return false;
		}
		return k == 0 ? SteamHarness.working(this.minecraft.player) : RigOctoWork.shape(this.minecraft.player) == TILE_ACTIONS[k] - RigOcto.BUILD_BASE;
	}

	/** The harness tile under the pointer, or -1. */
	private int tile(double mouseX, double mouseY) {
		if (!this.menu.harness()) {
			return -1;
		}
		double dx = mouseX - this.leftPos - TILES_X, dy = mouseY - this.topPos - TILES_Y;
		if (dy < 0.0 || dy >= 16.0 || dx < 0.0) {
			return -1;
		}
		int k = (int)(dx / TILE);
		return k < TILE_ACTIONS.length && dx - k * TILE < 16.0 ? k : -1;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		int k = this.tile(event.x(), event.y());
		if (k >= 0) {
			ClientPlayNetworking.send(new RigNet.Use(TILE_ACTIONS[k]));
			this.minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
				com.jaymospowers.core.RetroSounds.WHEEL_TICK_RIG, 1.0F, 0.25F));
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	protected void extractTooltip(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		super.extractTooltip(graphics, mouseX, mouseY);
		int k = this.tile(mouseX, mouseY);
		if (k >= 0) {
			UiStyle.tip(graphics, this.font, Component.translatable("gui.jaymospowers.rig_menu." + TILE_NAMES[k]), mouseX, mouseY);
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
		if (this.menu.harness()) {
			com.jaymospowers.client.UiStyle.title(graphics, this.font, this.title, this.titleLabelX, this.titleLabelY, this.imageWidth - 16, BRASS);
			graphics.text(this.font, this.playerInventoryTitle, this.inventoryLabelX, this.inventoryLabelY, DIM);
			graphics.text(this.font, Component.translatable("gui.jaymospowers.rig_octo_hold.fuel"), RigOctoHoldMenu.FUEL_X, RigOctoHoldMenu.FUEL_Y - 10, DIM, false);
			if (this.minecraft.player != null) {
				Component steam = Component.translatable("gui.jaymospowers.steam_harness_hold.steam", Math.round(SteamHarness.steamShare(this.minecraft.player) * 100.0F));
				graphics.text(this.font, steam, BAR_X, BAR_Y + 7, TEXT, false);
			}
			return;
		}
		com.jaymospowers.client.UiStyle.title(graphics, this.font, this.title, this.titleLabelX, this.titleLabelY, this.imageWidth - 16, ACCENT);
		graphics.text(this.font, this.playerInventoryTitle, this.inventoryLabelX, this.inventoryLabelY, DIM);
		graphics.text(this.font, Component.translatable("gui.jaymospowers.rig_octo_hold.fuel"), RigOctoHoldMenu.FUEL_X, RigOctoHoldMenu.FUEL_Y - 10, DIM, false);
		if (this.minecraft.player != null) {
			Component charge = Component.translatable("gui.jaymospowers.rig_octo_hold.charge", Math.round(Rig.chargeShare(this.minecraft.player) * 100.0F));
			graphics.text(this.font, charge, BAR_X, BAR_Y + 7, TEXT, false);
		}
	}
}
