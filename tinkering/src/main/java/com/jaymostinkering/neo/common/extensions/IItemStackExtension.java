package com.jaymostinkering.neo.common.extensions;

import com.jaymostinkering.neo.capabilities.ItemCapability;
import com.jaymostinkering.neo.common.ItemAbility;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import org.jetbrains.annotations.Nullable;

/** Capability lookups on item stacks, as NeoForge's IItemStackExtension */
public interface IItemStackExtension {
  /** What is left in the grid after crafting with this stack, as NeoForge's getCraftingRemainingItem */
  default ItemStack getCraftingRemainingItem() {
    ItemStack self = (ItemStack) (Object) this;
    ItemStackTemplate remainder = self.getItem().getCraftingRemainder(self);
    return remainder == null ? ItemStack.EMPTY : remainder.create();
  }

  default boolean hasCraftingRemainingItem() {
    ItemStack self = (ItemStack) (Object) this;
    return self.getItem().getCraftingRemainder(self) != null;
  }

  /** Whether this stack can do the action, such as cast a fishing rod */
  default boolean canPerformAction(ItemAbility ability) {
    return ItemAbility.canPerform((ItemStack) (Object) this, ability);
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
