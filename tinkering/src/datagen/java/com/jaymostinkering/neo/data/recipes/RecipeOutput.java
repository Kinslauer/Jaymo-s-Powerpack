package com.jaymostinkering.neo.data.recipes;

import com.jaymostinkering.neo.common.conditions.ICondition;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.crafting.Recipe;
import org.jspecify.annotations.Nullable;

/**
 * Where generated recipes go, with NeoForge's additions the recipe builders of Mantle and Tinkers' Construct use:
 * recipes named by plain id and load conditions.
 */
public interface RecipeOutput extends net.minecraft.data.recipes.RecipeOutput {
  /** Saves a recipe under the id */
  default void accept(Identifier id, Recipe<?> recipe, @Nullable AdvancementHolder advancement) {
    accept(key(id), recipe, advancement);
  }

  /** Saves a recipe under the id, loaded only when the conditions pass */
  default void accept(Identifier id, Recipe<?> recipe, @Nullable AdvancementHolder advancement, ICondition... conditions) {
    withConditions(conditions).accept(key(id), recipe, advancement);
  }

  /** An output whose recipes are loaded only when the conditions pass, on top of any this output already has */
  RecipeOutput withConditions(ICondition... conditions);

  /** The registry key of a recipe id */
  static ResourceKey<Recipe<?>> key(Identifier id) {
    return ResourceKey.create(Registries.RECIPE, id);
  }
}
