package com.jaymostinkering.neo.items;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

import java.util.List;

/** Reads single slots out of a container component, which vanilla only hands out whole */
public final class ContainerContents {
  private ContainerContents() {}

  /** A copy of the stack in the slot, or empty if the component is shorter than that */
  public static ItemStack get(ItemContainerContents contents, int slot) {
    if (slot < 0 || slot >= contents.size()) {
      return ItemStack.EMPTY;
    }
    List<ItemStack> copies = contents.itemCopies().toList();
    return copies.get(slot);
  }
}
