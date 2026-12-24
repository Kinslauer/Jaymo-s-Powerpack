package com.jaymostinkering.neo.items;

import net.minecraft.world.item.ItemStack;

/** Helpers for item handlers, as NeoForge's ItemHandlerHelper */
public final class ItemHandlerHelper {
  private ItemHandlerHelper() {}

  /** Puts the stack into the handler, filling slots in order; returns what is left over */
  public static ItemStack insertItem(IItemHandler dest, ItemStack stack, boolean simulate) {
    if (dest == null || stack.isEmpty()) {
      return stack;
    }
    for (int i = 0; i < dest.getSlots(); i++) {
      stack = dest.insertItem(i, stack, simulate);
      if (stack.isEmpty()) {
        return ItemStack.EMPTY;
      }
    }
    return stack;
  }

  /** Puts the stack in, stacking onto matching slots first */
  public static ItemStack insertItemStacked(IItemHandler inventory, ItemStack stack, boolean simulate) {
    if (inventory == null || stack.isEmpty()) {
      return stack;
    }
    if (!stack.isStackable()) {
      return insertItem(inventory, stack, simulate);
    }
    int sizeInventory = inventory.getSlots();
    for (int i = 0; i < sizeInventory; i++) {
      ItemStack slot = inventory.getStackInSlot(i);
      if (ItemStack.isSameItemSameComponents(slot, stack)) {
        stack = inventory.insertItem(i, stack, simulate);
        if (stack.isEmpty()) {
          return ItemStack.EMPTY;
        }
      }
    }
    if (!stack.isEmpty()) {
      for (int i = 0; i < sizeInventory; i++) {
        if (inventory.getStackInSlot(i).isEmpty()) {
          stack = inventory.insertItem(i, stack, simulate);
          if (stack.isEmpty()) {
            return ItemStack.EMPTY;
          }
        }
      }
    }
    return stack;
  }
}
