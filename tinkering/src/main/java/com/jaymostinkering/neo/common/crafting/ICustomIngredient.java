package com.jaymostinkering.neo.common.crafting;

import net.fabricmc.fabric.api.recipe.v1.ingredient.CustomIngredient;
import net.fabricmc.fabric.api.recipe.v1.ingredient.CustomIngredientSerializer;
import net.minecraft.core.Holder;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.stream.Stream;

/**
 * A custom ingredient written as NeoForge's ICustomIngredient, on top of Fabric's {@link CustomIngredient}: implement
 * {@link #test}, {@link #getItems}, {@link #isSimple} and {@link #getType}, and {@link #toVanilla()} wraps it.
 */
public interface ICustomIngredient extends CustomIngredient {
  /** The stacks to show as matching */
  Stream<ItemStack> getItems();

  /** Whether matching only looks at the item, so the list from {@link #getItems()} decides it */
  boolean isSimple();

  /** The type of this ingredient */
  IngredientType<?> getType();

  @Override
  default Stream<Holder<Item>> items() {
    return getItems().filter(stack -> !stack.isEmpty()).map(ItemStack::typeHolder).distinct();
  }

  @Override
  default boolean requiresTesting() {
    return !isSimple();
  }

  @Override
  default CustomIngredientSerializer<?> getSerializer() {
    return getType().serializer();
  }
}
