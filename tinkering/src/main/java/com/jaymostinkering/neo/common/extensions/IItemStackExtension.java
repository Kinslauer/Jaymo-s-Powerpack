package com.jaymostinkering.neo.common.extensions;

import com.jaymostinkering.neo.capabilities.ItemCapability;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import org.jetbrains.annotations.Nullable;

/** Capability lookups on item stacks, as NeoForge's IItemStackExtension */
public interface IItemStackExtension {
  /** What is left in the grid after crafting with this stack, as NeoForge's getCraftingRemainingItem */
  default ItemStack getCraftingRemainingItem() {
    ItemStackTemplate remainder = ((ItemStack) (Object) this).getItem().getCraftingRemainder();
    return remainder == null ? ItemStack.EMPTY : remainder.create();
  }

  default boolean hasCraftingRemainingItem() {
    return ((ItemStack) (Object) this).getItem().getCraftingRemainder() != null;
  }

  @Nullable
  default <T> T getCapability(ItemCapability<T, Void> capability) {
    return capability.getCapability((ItemStack) (Object) this);
  }

  @Nullable
  default <T, C> T getCapability(ItemCapability<T, C> capability, @Nullable C context) {
    return capability.getCapability((ItemStack) (Object) this, context);
  }
}
