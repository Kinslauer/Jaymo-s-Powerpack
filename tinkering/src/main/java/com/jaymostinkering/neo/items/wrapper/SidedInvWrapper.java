package com.jaymostinkering.neo.items.wrapper;

import com.jaymostinkering.neo.items.IItemHandlerModifiable;
import net.minecraft.core.Direction;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/** The slots a worldly container shows to one side, as NeoForge's SidedInvWrapper */
public class SidedInvWrapper implements IItemHandlerModifiable {
  protected final WorldlyContainer inv;
  @Nullable
  protected final Direction side;

  public SidedInvWrapper(WorldlyContainer inv, @Nullable Direction side) {
    this.inv = inv;
    this.side = side;
  }

  private int[] slots() {
    return side == null ? java.util.stream.IntStream.range(0, inv.getContainerSize()).toArray() : inv.getSlotsForFace(side);
  }

  /** The container slot behind a handler slot, or -1 */
  protected int getSlot(int slot) {
    int[] slots = slots();
    return slot >= 0 && slot < slots.length ? slots[slot] : -1;
  }

  @Override
  public int getSlots() {
    return slots().length;
  }

  @Override
  public ItemStack getStackInSlot(int slot) {
    int i = getSlot(slot);
    return i == -1 ? ItemStack.EMPTY : inv.getItem(i);
  }

  @Override
  public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
    if (stack.isEmpty()) {
      return ItemStack.EMPTY;
    }
    int i = getSlot(slot);
    if (i == -1 || !inv.canPlaceItem(i, stack) || (side != null && !inv.canPlaceItemThroughFace(i, stack, side))) {
      return stack;
    }
    ItemStack existing = inv.getItem(i);
    int limit = Math.min(inv.getMaxStackSize(), stack.getMaxStackSize());
    if (!existing.isEmpty()) {
      if (!ItemStack.isSameItemSameComponents(stack, existing)) {
        return stack;
      }
      limit -= existing.getCount();
    }
    if (limit <= 0) {
      return stack;
    }
    int moved = Math.min(limit, stack.getCount());
    if (!simulate) {
      inv.setItem(i, existing.isEmpty() ? stack.copyWithCount(moved) : existing.copyWithCount(existing.getCount() + moved));
      inv.setChanged();
    }
    return moved == stack.getCount() ? ItemStack.EMPTY : stack.copyWithCount(stack.getCount() - moved);
  }

  @Override
  public ItemStack extractItem(int slot, int amount, boolean simulate) {
    if (amount == 0) {
      return ItemStack.EMPTY;
    }
    int i = getSlot(slot);
    if (i == -1) {
      return ItemStack.EMPTY;
    }
    ItemStack existing = inv.getItem(i);
    if (existing.isEmpty() || (side != null && !inv.canTakeItemThroughFace(i, existing, side))) {
      return ItemStack.EMPTY;
    }
    int taken = Math.min(amount, existing.getCount());
    if (simulate) {
      return existing.copyWithCount(taken);
    }
    ItemStack result = inv.removeItem(i, taken);
    inv.setChanged();
    return result;
  }

  @Override
  public void setStackInSlot(int slot, ItemStack stack) {
    int i = getSlot(slot);
    if (i != -1) {
      inv.setItem(i, stack);
    }
  }

  @Override
  public int getSlotLimit(int slot) {
    return inv.getMaxStackSize();
  }

  @Override
  public boolean isItemValid(int slot, ItemStack stack) {
    int i = getSlot(slot);
    return i != -1 && inv.canPlaceItem(i, stack);
  }
}
