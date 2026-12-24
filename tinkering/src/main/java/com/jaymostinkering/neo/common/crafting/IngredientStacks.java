package com.jaymostinkering.neo.common.crafting;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.List;

/** The stacks an ingredient shows, as NeoForge's Ingredient#getItems: custom ingredients give their own display stacks */
public final class IngredientStacks {
  private IngredientStacks() {}

  /** Stacks matching the ingredient, for display and for lists of representative items */
  public static List<ItemStack> of(Ingredient ingredient) {
    if (ingredient.getCustomIngredient() instanceof ICustomIngredient custom) {
      return custom.getItems().toList();
    }
    return ingredient.items().map(ItemStack::new).toList();
  }
}
