package com.jaymospowers.rig;

import net.minecraft.core.NonNullList;
import net.minecraft.resources.Identifier;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The Octo Core's hold ({@link RigOctoWork}): a tool slot and a weapon slot down the left, the twelve block slots in a
 * block of four by three, the four fuel slots on the right and the pressure tank's slot under them, with your inventory
 * under it all. Its slots are kept on the
 * worn Core item: every change is written straight back to it. Drawn by the client's RigOctoHoldScreen.
 * <p>A steam work harness ({@link SteamHarness}) has the same hold less the weapon and the tank (their slots are there but
 * shut), and its screen carries the build shapes and the arms' switch.
 */
public class RigOctoHoldMenu extends AbstractContainerMenu {
	/** Where the slots sit: the tool and weapon column, the blocks, the fuel, the tank; the player's inventory under them. */
	public static final int TOOL_X = 8, TOOL_Y = 20, WEAPON_Y = 56, BLOCKS_X = 38, BLOCKS_Y = 20, FUEL_X = 134, FUEL_Y = 20, TANK_X = 134, TANK_Y = 78, INVENTORY_Y = 104;
	public static final int WIDTH = 176, HEIGHT = 186;

	private final SimpleContainer hold;
	private final @Nullable Player owner;
	private final ItemStack core;
	/** Whether it's a steam harness's hold (no weapon, no tank). */
	private final boolean harness;

	/** Client side. */
	public RigOctoHoldMenu(int id, Inventory inventory) {
		this(id, inventory, false);
	}

	/** Client side, an Octo Core's hold or ({@code harness}) a steam harness's. */
	RigOctoHoldMenu(int id, Inventory inventory, boolean harness) {
		this(id, inventory, new SimpleContainer(RigOctoWork.SIZE), null, harness);
	}

	/** Server side: the worn Core's hold. */
	public RigOctoHoldMenu(int id, Inventory inventory, Player owner) {
		this(id, inventory, owner, false);
	}

	/** Server side: the worn Core's hold, or ({@code harness}) the worn steam harness's. */
	RigOctoHoldMenu(int id, Inventory inventory, Player owner, boolean harness) {
		this(id, inventory, holdOf(harness ? SteamHarness.worn(owner) : Rig.core(owner)), owner, harness);
	}

	private RigOctoHoldMenu(int id, Inventory inventory, SimpleContainer hold, @Nullable Player owner, boolean harness) {
		super(harness ? SteamHarness.MENU : RigOctoWork.MENU, id);
		this.hold = hold;
		this.owner = owner;
		this.harness = harness;
		this.core = owner == null ? ItemStack.EMPTY : harness ? SteamHarness.worn(owner) : Rig.core(owner);
		if (hold instanceof Kept kept) {
			// every change goes straight back onto the Core
			kept.core = this.core;
		}
		this.addSlot(new Kind(hold, RigOctoWork.TOOL, TOOL_X, TOOL_Y, 0, Identifier.withDefaultNamespace("container/slot/pickaxe"), harness));
		this.addSlot(new Kind(hold, RigOctoWork.WEAPON, TOOL_X, WEAPON_Y, 1, Identifier.withDefaultNamespace("container/slot/sword"), harness));
		for (int i = 0; i < RigOctoWork.BLOCK_SLOTS; i++) {
			this.addSlot(new Kind(hold, RigOctoWork.BLOCKS + i, BLOCKS_X + i % 4 * 18, BLOCKS_Y + i / 4 * 18, 2, null, harness));
		}
		for (int i = 0; i < RigOctoWork.FUEL_SLOTS; i++) {
			this.addSlot(new Kind(hold, RigOctoWork.FUEL + i, FUEL_X + i % 2 * 18, FUEL_Y + i / 2 * 18, 3, null, harness));
		}
		this.addSlot(new Kind(hold, RigOctoWork.TANK, TANK_X, TANK_Y, 4, null, harness));
		this.addStandardInventorySlots(inventory, 8, INVENTORY_Y);
	}

	/** The server's copy of the hold: written back onto the Core whenever it changes. */
	private static final class Kept extends SimpleContainer {
		ItemStack core = ItemStack.EMPTY;

		Kept() {
			super(RigOctoWork.SIZE);
		}

		@Override
		public void setChanged() {
			super.setChanged();
			RigOctoWork.setHold(this.core, this.getItems());
		}
	}

	private static SimpleContainer holdOf(ItemStack core) {
		NonNullList<ItemStack> items = RigOctoWork.hold(core);
		SimpleContainer container = new Kept();
		for (int i = 0; i < items.size(); i++) {
			container.setItem(i, items.get(i));
		}
		return container;
	}

	/** A hold slot that takes only its own kind: 0 tool, 1 weapon, 2 blocks, 3 fuel, 4 the tank. A harness's weapon and tank slots are shut. */
	private static final class Kind extends Slot {
		private final int kind;
		private final @Nullable Identifier icon;
		private final boolean shut;

		Kind(SimpleContainer container, int index, int x, int y, int kind, @Nullable Identifier icon, boolean harness) {
			super(container, index, x, y);
			this.kind = kind;
			this.icon = icon;
			this.shut = harness && (kind == 1 || kind == 4);
		}

		@Override
		public boolean mayPlace(ItemStack stack) {
			return !this.shut && accepts(this.kind, stack);
		}

		@Override
		public boolean isActive() {
			return !this.shut;
		}

		@Override
		public int getMaxStackSize() {
			return this.kind < 2 || this.kind == 4 ? 1 : super.getMaxStackSize();
		}

		@Override
		public @Nullable Identifier getNoItemIcon() {
			return this.icon;
		}
	}

	static boolean accepts(int kind, ItemStack stack) {
		return switch (kind) {
			case 0 -> RigOctoWork.isTool(stack);
			case 1 -> RigOctoWork.isWeapon(stack);
			case 2 -> RigOctoWork.isBlock(stack);
			case 4 -> RigOctoWork.isTank(stack);
			default -> RigOctoWork.isFuel(stack);
		};
	}

	/** Whether it's a steam harness's hold. */
	public boolean harness() {
		return this.harness;
	}

	@Override
	public boolean stillValid(Player player) {
		// open while the same Core (or harness) is worn
		if (this.owner == null) {
			return true;
		}
		return this.harness ? SteamHarness.worn(player) == this.core && !this.core.isEmpty() : Rig.core(player) == this.core && RigOcto.is(this.core);
	}

	@Override
	public ItemStack quickMoveStack(Player player, int index) {
		Slot slot = this.slots.get(index);
		if (!slot.hasItem()) {
			return ItemStack.EMPTY;
		}
		ItemStack stack = slot.getItem();
		ItemStack moved = stack.copy();
		int own = RigOctoWork.SIZE, end = this.slots.size();
		if (index < own) {
			if (!this.moveItemStackTo(stack, own, end, true)) {
				return ItemStack.EMPTY;
			}
		} else {
			// into the first part of the hold that takes it: the tank, the tool, the weapon, the fuel, then the blocks
			boolean placed = !this.harness && RigOctoWork.isTank(stack) && this.moveItemStackTo(stack, RigOctoWork.TANK, RigOctoWork.TANK + 1, false)
				|| RigOctoWork.isTool(stack) && this.moveItemStackTo(stack, RigOctoWork.TOOL, RigOctoWork.TOOL + 1, false)
				|| !this.harness && RigOctoWork.isWeapon(stack) && this.moveItemStackTo(stack, RigOctoWork.WEAPON, RigOctoWork.WEAPON + 1, false)
				|| RigOctoWork.isFuel(stack) && this.moveItemStackTo(stack, RigOctoWork.FUEL, RigOctoWork.FUEL + RigOctoWork.FUEL_SLOTS, false)
				|| RigOctoWork.isBlock(stack) && this.moveItemStackTo(stack, RigOctoWork.BLOCKS, RigOctoWork.BLOCKS + RigOctoWork.BLOCK_SLOTS, false);
			if (!placed) {
				return ItemStack.EMPTY;
			}
		}
		if (stack.isEmpty()) {
			slot.setByPlayer(ItemStack.EMPTY);
		} else {
			slot.setChanged();
		}
		return moved;
	}
}
