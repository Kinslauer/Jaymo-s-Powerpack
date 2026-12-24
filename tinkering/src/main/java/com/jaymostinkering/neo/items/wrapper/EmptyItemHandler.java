package com.jaymostinkering.neo.items.wrapper;

import com.jaymostinkering.neo.items.IItemHandlerModifiable;
import net.minecraft.world.item.ItemStack;

/** An inventory with no slots, as NeoForge's EmptyItemHandler */
public class EmptyItemHandler implements IItemHandlerModifiable {
  public static final EmptyItemHandler INSTANCE = new EmptyItemHandler();

  @Override
  public int getSlots() {
    return 0;
  }

  @Override
  public ItemStack getStackInSlot(int slot) {
    return ItemStack.EMPTY;
  }

  @Override
  public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
    return stack;
  }

  @Override
  public ItemStack extractItem(int slot, int amount, boolean simulate) {
    return ItemStack.EMPTY;
  }

  @Override
  public void setStackInSlot(int slot, ItemStack stack) {}

  @Override
  public int getSlotLimit(int slot) {
    return 0;
  }

  @Override
  public boolean isItemValid(int slot, ItemStack stack) {
    return false;
  }
}
