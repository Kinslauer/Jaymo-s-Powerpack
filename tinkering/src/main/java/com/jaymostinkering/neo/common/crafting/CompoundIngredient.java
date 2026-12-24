package com.jaymostinkering.neo.common.crafting;

import net.fabricmc.fabric.api.recipe.v1.ingredient.DefaultCustomIngredients;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.List;

/** NeoForge's CompoundIngredient, made with Fabric's ingredient matching any of its parts */
public final class CompoundIngredient {
  private CompoundIngredient() {}

  public static Ingredient of(Ingredient... children) {
    if (children.length == 1) {
      return children[0];
    }
    return DefaultCustomIngredients.any(children);
  }

  public static Ingredient of(List<Ingredient> children) {
    return of(children.toArray(Ingredient[]::new));
  }
}
