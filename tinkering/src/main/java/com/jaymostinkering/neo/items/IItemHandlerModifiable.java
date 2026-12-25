package com.jaymostinkering.neo.items;

import net.minecraft.world.item.ItemStack;

/** An item handler whose slots can be set outright, as NeoForge's IItemHandlerModifiable */
public interface IItemHandlerModifiable extends IItemHandler {
  void setStackInSlot(int slot, ItemStack stack);
}
