package com.jaymospowers.baubles;

import com.jaymospowers.power.xenoform.XenoBandItem;
import com.jaymospowers.power.xenoform.XenoBands;
import java.util.List;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ArmorSlot;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * The worn panel: the survival inventory (armour, off hand, its own 2x2 crafting grid, the pack) with a two-column panel
 * on its left holding the bauble slots, or on its other tab another mod's ({@link WornWing}: Kingdoms' harness). Both
 * tabs' slots are always in the menu, in the same places; which shows is the client's ({@link #tab}). The crafting grid
 * is the player's inventory menu's own, which works the recipe out. Drawn by the client's BaublesScreen.
 */
public class BaublesMenu extends AbstractContainerMenu {
	/** The panel: its first slot, and its columns. */
	public static final int PANEL_X = -45, PANEL_Y = 8, COLUMNS = 2, STEP = 18;
	private static final EquipmentSlot[] ARMOUR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
	private static final List<Identifier> ARMOUR_SPRITES = List.of(InventoryMenu.EMPTY_ARMOR_SLOT_HELMET, InventoryMenu.EMPTY_ARMOR_SLOT_CHESTPLATE,
		InventoryMenu.EMPTY_ARMOR_SLOT_LEGGINGS, InventoryMenu.EMPTY_ARMOR_SLOT_BOOTS);

	/** Which tab's slots show, client side: 0 the baubles, 1 the wing. */
	public int tab;
	/** How many slots the wing has (0 without one), and where each part of the menu starts. */
	public final int wing;
	private final int armour, offhand, result, pack;
	private final Player player;
	private final Container baubles;

	/** Client side. */
	public BaublesMenu(int id, Inventory inventory) {
		this(id, inventory, new SimpleContainer(Baubles.SIZE));
	}

	public BaublesMenu(int id, Inventory inventory, Container baubles) {
		super(Baubles.MENU, id);
		this.baubles = baubles;
		this.player = inventory.player;
		for (int i = 0; i < Baubles.SIZE; i++) {
			int slot = i;
			this.addSlot(new Slot(baubles, i, x(i), y(i)) {
				@Override
				public boolean mayPlace(ItemStack stack) {
					return slot == HandPlace.SLOT ? HandPlace.fits(player, stack) : Baubles.fits(slot, stack);
				}

				@Override
				public boolean mayPickup(Player player) {
					return !Bonds.clinging(player, this.getItem())
						&& !(slot == Baubles.WRIST_SLOT && XenoBandItem.isBand(this.getItem()) && XenoBands.stuck(player));
				}

				@Override
				public int getMaxStackSize() {
					return 1;
				}

				@Override
				public boolean isActive() {
					// (with the harness tab, the hands are there)
					return shows(0) && (slot != HandPlace.SLOT || BaublesMenu.this.wing == 0);
				}
			});
		}
		List<Slot> given = WornWing.slots == null ? List.of() : WornWing.slots.apply(this.player);
		this.wing = given.size();
		for (int i = 0; i < this.wing; i++) {
			Slot theirs = given.get(i);
			this.addSlot(new Slot(theirs.container, theirs.getContainerSlot(), x(i), y(i)) {
				@Override
				public boolean mayPlace(ItemStack stack) {
					return theirs.mayPlace(stack);
				}

				@Override
				public boolean mayPickup(Player player) {
					return theirs.mayPickup(player);
				}

				@Override
				public int getMaxStackSize() {
					return theirs.getMaxStackSize();
				}

				@Override
				public int getMaxStackSize(ItemStack stack) {
					return theirs.getMaxStackSize(stack);
				}

				@Override
				public boolean isActive() {
					return shows(1);
				}
			});
		}
		this.armour = this.slots.size();
		for (int i = 0; i < ARMOUR.length; i++) {
			this.addSlot(new ArmorSlot(inventory, this.player, ARMOUR[i], 39 - i, 8, 8 + i * STEP, ARMOUR_SPRITES.get(i)));
		}
		this.offhand = this.slots.size();
		this.addSlot(new Slot(inventory, Inventory.SLOT_OFFHAND, 77, 62) {
			@Override
			public void setByPlayer(ItemStack stack, ItemStack was) {
				BaublesMenu.this.player.onEquipItem(EquipmentSlot.OFFHAND, was, stack);
				super.setByPlayer(stack, was);
			}

			@Override
			public Identifier getNoItemIcon() {
				return InventoryMenu.EMPTY_ARMOR_SLOT_SHIELD;
			}
		});
		CraftingContainer grid = this.player.inventoryMenu.getCraftSlots();
		this.result = this.slots.size();
		this.addSlot(new ResultSlot(this.player, grid, this.player.inventoryMenu.getResultSlot().container, 0, 154, 28));
		for (int i = 0; i < 4; i++) {
			this.addSlot(new Slot(grid, i, 98 + i % 2 * STEP, 18 + i / 2 * STEP));
		}
		this.pack = this.slots.size();
		this.addStandardInventorySlots(inventory, 8, 84);
	}

	/** Where a place of the panel sits. */
	private static int x(int i) {
		return PANEL_X + i % COLUMNS * STEP;
	}

	private static int y(int i) {
		return PANEL_Y + i / COLUMNS * STEP;
	}

	private boolean shows(int which) {
		return !this.player.level().isClientSide() || this.tab == which;
	}

	/** How many slots a tab has, and the menu index of its first. */
	public int size(int which) {
		return which == 1 ? this.wing : this.wing == 0 ? Baubles.SIZE : HandPlace.SLOT;
	}

	public int first(int which) {
		return which == 0 ? 0 : Baubles.SIZE;
	}

	/** A band that won't come off yet says why ({@link XenoBands#stuck}; the slot itself doesn't let it go). */
	@Override
	public void clicked(int slot, int button, ContainerInput input, Player player) {
		if (slot == Baubles.WRIST_SLOT && player instanceof ServerPlayer server && XenoBands.stuck(server)) {
			XenoBands.holdsFast(server);
		}
		super.clicked(slot, button, input, player);
	}

	/** A slot's square: {@code id} is the slot's menu index (the baubles, then the wing). */
	@Override
	public boolean clickMenuButton(Player player, int id) {
		if (id < 0 || id >= Baubles.SIZE + this.wing || !(player instanceof ServerPlayer server)) {
			return false;
		}
		if (id < Baubles.SIZE) {
			Baubles.toggleHidden(server, id);
		} else {
			WornWing.toggle.accept(server, id - Baubles.SIZE);
		}
		return true;
	}

	@Override
	public boolean stillValid(Player player) {
		return this.baubles.stillValid(player);
	}

	@Override
	public void removed(Player player) {
		super.removed(player);
		if (!player.level().isClientSide()) {
			// what was left in the crafting grid goes back to the pack, as it does when the inventory closes
			player.inventoryMenu.removed(player);
		}
	}

	@Override
	public boolean canTakeItemForPickAll(ItemStack carried, Slot target) {
		return target.index != this.result && super.canTakeItemForPickAll(carried, target);
	}

	@Override
	public ItemStack quickMoveStack(Player player, int index) {
		Slot slot = this.slots.get(index);
		if (!slot.hasItem()) {
			return ItemStack.EMPTY;
		}
		ItemStack stack = slot.getItem();
		ItemStack moved = stack.copy();
		int end = this.slots.size();
		if (index < this.pack) {
			if (!this.moveItemStackTo(stack, this.pack, end, index <= this.result)) {
				return ItemStack.EMPTY;
			}
			if (index == this.result) {
				slot.onQuickCraft(stack, moved);
			}
		} else {
			if (HandPlace.wristRoom(player, stack)) {
				// a boxing piece (or a hidden blade) goes on the free wrist beside the one worn, not in its place
				ItemStack one = stack.split(1);
				if (player instanceof net.minecraft.server.level.ServerPlayer server) {
					HandPlace.wear(server, one);
				}
				settle(slot, stack);
				return ItemStack.EMPTY;
			}
			// (as in the plain inventory: blocks, and weapons for the back, are sorted rather than put on)
			for (int i = 0; i < Baubles.SIZE; i++) {
				Slot target = this.slots.get(i);
				if (!target.hasItem() && !(stack.getItem() instanceof net.minecraft.world.item.BlockItem) && Baubles.quickFits(i, stack)
					&& target.mayPlace(stack)) {
					target.setByPlayer(stack.split(1));
					settle(slot, stack);
					return ItemStack.EMPTY;
				}
			}
			// a harness piece goes on in its own place of the harness, as from the survival inventory (with Jaymo's Kingdoms)
			if (com.jaymospowers.compat.KingdomsCompat.quickEquipHarness(player, slot)) {
				return ItemStack.EMPTY;
			}
			int hotbar = this.pack + 27;
			if (!this.moveItemStackTo(stack, this.armour, this.offhand, false)
				&& !(index < hotbar ? this.moveItemStackTo(stack, hotbar, end, false) : this.moveItemStackTo(stack, this.pack, hotbar, false))) {
				return ItemStack.EMPTY;
			}
		}
		settle(slot, stack);
		if (stack.getCount() == moved.getCount()) {
			return ItemStack.EMPTY;
		}
		slot.onTake(player, stack);
		if (index == this.result) {
			player.drop(stack, false, net.minecraft.util.Prediction.PREDICTED);
		}
		return moved;
	}

	/**
	 * A right-click on {@code from}, one of this screen's inventory slots ({@link RightClickEquip}): one of its wearable stack
	 * goes in a free bauble slot here that takes it, lanterns and other placeable blocks too. True if it did. Both sides
	 * make the same move, as for any click within the menu.
	 */
	boolean wearFrom(Slot from) {
		ItemStack stack = from.getItem();
		for (int i = 0; i < Baubles.SIZE; i++) {
			Slot target = this.slots.get(i);
			if (!target.hasItem() && Baubles.quickFits(i, stack) && target.mayPlace(stack)) {
				target.setByPlayer(stack.split(1));
				settle(from, stack);
				return true;
			}
		}
		return false;
	}

	private static void settle(Slot slot, ItemStack stack) {
		if (stack.isEmpty()) {
			slot.setByPlayer(ItemStack.EMPTY);
		} else {
			// (set, not only marked: a slot may be a view that has to be told what is left)
			slot.setByPlayer(stack);
		}
	}
}
