package com.jaymostinkering.neo.items;

import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * A menu slot over an item handler that never hands out the handler's own stack: reads give a copy and changes are
 * written back whole. As NeoForge's ItemHandlerCopySlot; the handler must be modifiable.
 */
public class ItemHandlerCopySlot extends Slot {
  private static final Container EMPTY = new SimpleContainer(0);
  private final IItemHandlerModifiable itemHandler;
  private final int index;

  public ItemHandlerCopySlot(IItemHandler itemHandler, int index, int xPosition, int yPosition) {
    super(EMPTY, index, xPosition, yPosition);
    if (!(itemHandler instanceof IItemHandlerModifiable modifiable)) {
      throw new IllegalArgumentException("Item handler for a copy slot must be modifiable");
    }
    this.itemHandler = modifiable;
    this.index = index;
  }

  public ItemHandlerCopySlot(SlotItemHandler slot) {
    this(slot.getItemHandler(), slot.getContainerSlot(), slot.x, slot.y);
  }

  /** The handler's stack, which must not be changed */
  protected ItemStack getStackCopy() {
    return itemHandler.getStackInSlot(index);
  }

  /** Writes the stack back to the handler */
  protected void setStackCopy(ItemStack stack) {
    itemHandler.setStackInSlot(index, stack);
  }

  public IItemHandler getItemHandler() {
    return itemHandler;
  }

  @Override
  public ItemStack getItem() {
    return getStackCopy().copy();
  }

  @Override
  public void set(ItemStack stack) {
    setStackCopy(stack);
    setChanged();
  }

  @Override
  public ItemStack remove(int amount) {
    ItemStack stack = getStackCopy().copy();
    ItemStack removed = stack.split(amount);
    setStackCopy(stack);
    return removed;
  }

  @Override
  public boolean mayPlace(ItemStack stack) {
    return !stack.isEmpty() && itemHandler.isItemValid(index, stack);
  }

  @Override
  public int getMaxStackSize() {
    return itemHandler.getSlotLimit(index);
  }

  @Override
  public boolean mayPickup(Player player) {
    return !itemHandler.extractItem(index, 1, true).isEmpty();
  }
}
