package com.jaymostinkering.neo.common;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;

/** Stands in for NeoForge's {@code getCraftingRemainingItem}: 26.3 keeps the remainder as a template, which may be missing */
public final class CraftingRemainder {
  private CraftingRemainder() {}

  /** The item left behind after crafting with the stack, or empty */
  public static ItemStack of(ItemStack stack) {
    ItemStackTemplate remainder = stack.getCraftingRemainder();
    return remainder == null ? ItemStack.EMPTY : remainder.create();
  }

  /** Whether the item leaves something behind after crafting */
  public static boolean has(Item item) {
    return item.getCraftingRemainder() != null;
  }
}
