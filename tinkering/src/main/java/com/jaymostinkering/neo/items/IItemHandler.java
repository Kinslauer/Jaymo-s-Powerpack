package com.jaymostinkering.neo.items;

import net.minecraft.world.item.ItemStack;

/** Slots of items, as NeoForge's IItemHandler */
public interface IItemHandler {
  int getSlots();

  /** The stack in a slot; don't change it */
  ItemStack getStackInSlot(int slot);

  /** Puts the stack in, returning what is left over */
  ItemStack insertItem(int slot, ItemStack stack, boolean simulate);

  /** Takes up to the amount out */
  ItemStack extractItem(int slot, int amount, boolean simulate);

  int getSlotLimit(int slot);

  boolean isItemValid(int slot, ItemStack stack);
}
