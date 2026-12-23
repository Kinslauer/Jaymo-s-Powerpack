package com.jaymostinkering.neo.fluids.capability;

import net.minecraft.world.item.ItemStack;

/** A fluid handler for an item stack, as NeoForge's IFluidHandlerItem: the container changes as it fills or drains */
public interface IFluidHandlerItem extends IFluidHandler {
  /** The item as it is now */
  ItemStack getContainer();
}
