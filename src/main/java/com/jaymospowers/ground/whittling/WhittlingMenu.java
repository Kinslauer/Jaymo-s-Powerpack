package com.jaymospowers.ground.whittling;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The whittling grid, as the knapping grid ({@code KnappingMenu}): server-authoritative, the client only sends which cell
 * it shaved ({@link #clickMenuButton}); the server keeps the wood (one bit a cell, synced as a data slot) and the sticks,
 * and fills the output when what is left is the pick's shape. The rock or flint stays in the off hand.
 */
public class WhittlingMenu extends AbstractContainerMenu {
	public static final int STICK = 0, RESULT = 1;
	/** The button that starts over on a fresh stick (the shaved one is spoiled). */
	public static final int START_OVER = Whittling.CELLS;
	private static final int PLAYER_END = 2 + 36;
	private static final float PITCH_LOW = 1.1F, PITCH_RANGE = 0.4F;

	private final boolean server;
	private final DataSlot wood = DataSlot.standalone();
	private final Container sticks = new SimpleContainer(1) {
		@Override
		public void setChanged() {
			super.setChanged();
			WhittlingMenu.this.slotsChanged(this);
		}
	};
	private final ResultContainer result = new ResultContainer();

	/** Client side. */
	public WhittlingMenu(int id, Inventory inventory) {
		this(id, inventory, ItemStack.EMPTY);
	}

	/** Server side: with the sticks the player held. */
	public WhittlingMenu(int id, Inventory inventory, ItemStack held) {
		super(Whittling.MENU, id);
		this.server = !inventory.player.level().isClientSide();
		this.wood.set(Whittling.FULL);
		this.addSlot(new Slot(sticks, 0, 14, 34) {
			@Override
			public boolean mayPlace(ItemStack stack) {
				return stack.is(Items.STICK);
			}
		});
		this.addSlot(new Slot(result, 0, 142, 34) {
			@Override
			public boolean mayPlace(ItemStack stack) {
				return false;
			}

			@Override
			public void onTake(Player player, ItemStack carried) {
				if (!player.getAbilities().instabuild) {
					sticks.removeItem(0, 1);
				}
				wood.set(Whittling.FULL);
				sound(player, SoundEvents.WOOD_BREAK, 1.3F);
				super.onTake(player, carried);
				update();
			}
		});
		this.addStandardInventorySlots(inventory, 8, 84);
		this.addDataSlot(wood);
		if (server && !held.isEmpty()) {
			sticks.setItem(0, held);
		}
	}

	public int wood() {
		return wood.get();
	}

	public boolean woodOn(int cell) {
		return (wood.get() >> cell & 1) != 0;
	}

	public ItemStack stick() {
		return sticks.getItem(0);
	}

	@Override
	public boolean clickMenuButton(Player player, int button) {
		if (!server || sticks.getItem(0).isEmpty() || !Whittling.carver(player.getOffhandItem())) {
			return false;
		}
		if (button == START_OVER) {
			if (wood.get() == Whittling.FULL) {
				return false;
			}
			spoil(player);
			return true;
		}
		if (button < 0 || button >= Whittling.CELLS || !woodOn(button)) {
			return false;
		}
		wood.set(wood.get() & ~(1 << button));
		sound(player, SoundEvents.WOOD_HIT, PITCH_LOW + player.getRandom().nextFloat() * PITCH_RANGE);
		if (wood.get() == 0) {
			// the whole stick shaved away
			spoil(player);
		} else {
			update();
		}
		return true;
	}

	/** The stick is ruined: one goes, and the next starts whole. */
	private void spoil(Player player) {
		if (!player.getAbilities().instabuild) {
			sticks.removeItem(0, 1);
		}
		wood.set(Whittling.FULL);
		sound(player, SoundEvents.WOOD_BREAK, 0.9F);
		update();
	}

	private void sound(Player player, SoundEvent event, float pitch) {
		if (server) {
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), event, SoundSource.PLAYERS, 0.7F, pitch);
		}
	}

	@Override
	public void slotsChanged(Container container) {
		super.slotsChanged(container);
		if (container == sticks) {
			update();
		}
	}

	private void update() {
		if (!server) {
			return;
		}
		boolean shaped = !sticks.getItem(0).isEmpty() && wood.get() == Whittling.mask();
		result.setItem(0, shaped ? Whittling.result() : ItemStack.EMPTY);
		broadcastChanges();
	}

	/** The rock or flint must stay in the off hand. */
	@Override
	public boolean stillValid(Player player) {
		return player.isAlive() && Whittling.carver(player.getOffhandItem());
	}

	@Override
	public boolean canTakeItemForPickAll(ItemStack carried, Slot target) {
		return target.container != result && super.canTakeItemForPickAll(carried, target);
	}

	@Override
	public ItemStack quickMoveStack(Player player, int index) {
		Slot slot = this.slots.get(index);
		if (!slot.hasItem()) {
			return ItemStack.EMPTY;
		}
		ItemStack stack = slot.getItem();
		ItemStack moved = stack.copy();
		if (index == RESULT) {
			player.getInventory().placeItemBackInInventory(stack.copy(), Prediction.SERVER_ONLY);
			slot.onTake(player, moved);
			return ItemStack.EMPTY;
		}
		if (index == STICK) {
			if (!this.moveItemStackTo(stack, 2, PLAYER_END, true)) {
				return ItemStack.EMPTY;
			}
		} else if (!stack.is(Items.STICK) || !this.moveItemStackTo(stack, STICK, STICK + 1, false)) {
			return ItemStack.EMPTY;
		}
		if (stack.isEmpty()) {
			slot.setByPlayer(ItemStack.EMPTY);
		} else {
			slot.setChanged();
		}
		return moved;
	}

	@Override
	public void removed(Player player) {
		super.removed(player);
		this.clearContainer(player, sticks);
	}
}
