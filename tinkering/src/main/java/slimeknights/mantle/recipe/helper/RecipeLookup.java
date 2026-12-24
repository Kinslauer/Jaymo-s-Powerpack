package slimeknights.mantle.recipe.helper;

import net.fabricmc.fabric.api.recipe.v1.sync.RecipeSynchronization;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.crafting.BlastingRecipe;
import net.minecraft.world.item.crafting.CampfireCookingRecipe;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeAccess;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.item.crafting.SmokingRecipe;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Finds recipes on either side. In 26.3 only the server keeps recipes; the client sees the recipes whose serializers
 * Fabric synchronizes, which Mantle's recipe serializer register asks for (see {@link #synchronize}).
 */
public final class RecipeLookup {
  private RecipeLookup() {}

  /** Gets every recipe of the type: all of them on the server, the synchronized ones on the client */
  public static <I extends RecipeInput, T extends Recipe<I>> Collection<RecipeHolder<T>> allOfType(RecipeAccess recipes, RecipeType<T> type) {
    if (recipes instanceof RecipeManager manager) {
      return manager.getAllOfType(type);
    }
    return recipes.getSynchronizedRecipes().getAllOfType(type);
  }

  /** Gets a recipe by ID: from all recipes on the server, from the synchronized ones on the client; null if not found */
  @Nullable
  public static RecipeHolder<?> byKey(RecipeAccess recipes, Identifier id) {
    ResourceKey<Recipe<?>> key = ResourceKey.create(Registries.RECIPE, id);
    if (recipes instanceof RecipeManager manager) {
      return manager.byKey(key).orElse(null);
    }
    return recipes.getSynchronizedRecipes().get(key);
  }

  /** Gets a recipe by ID if it has the given type; null if not found or another type */
  @Nullable
  @SuppressWarnings("unchecked")
  public static <T extends Recipe<?>> RecipeHolder<T> byKeyTyped(RecipeAccess recipes, RecipeType<T> type, Identifier id) {
    RecipeHolder<?> holder = byKey(recipes, id);
    return holder != null && holder.value().getType() == type ? (RecipeHolder<T>) holder : null;
  }

  /** Finds the first recipe matching the input: from all recipes on the server, from the synchronized ones on the client */
  public static <I extends RecipeInput, T extends Recipe<I>> Optional<RecipeHolder<T>> getRecipeFor(RecipeType<T> type, I input, Level level) {
    if (level.recipeAccess() instanceof RecipeManager manager) {
      return manager.getRecipeFor(type, input, level);
    }
    return level.recipeAccess().getSynchronizedRecipes().getFirstMatch(type, input, level);
  }

  /** Finds every recipe matching the input */
  public static <I extends RecipeInput, T extends Recipe<I>> List<RecipeHolder<T>> getRecipesFor(RecipeType<T> type, I input, Level level) {
    return allOfType(level.recipeAccess(), type).stream().filter(holder -> holder.value().matches(input, level)).toList();
  }

  /**
   * Sends the vanilla crafting and cooking recipes to clients, which Mantle book pages show by recipe ID.
   * The client otherwise only sees recipe book entries for recipes it has unlocked.
   */
  public static void synchronizeVanillaBookRecipes() {
    synchronize(ShapedRecipe.SERIALIZER);
    synchronize(ShapelessRecipe.SERIALIZER);
    synchronize(SmeltingRecipe.SERIALIZER);
    synchronize(BlastingRecipe.SERIALIZER);
    synchronize(SmokingRecipe.SERIALIZER);
    synchronize(CampfireCookingRecipe.SERIALIZER);
  }

  /** Sends recipes using this serializer to clients, so JEI and books can show them */
  public static <S extends RecipeSerializer<?>> S synchronize(S serializer) {
    RecipeSynchronization.synchronizeRecipeSerializer(serializer);
    return serializer;
  }
}
