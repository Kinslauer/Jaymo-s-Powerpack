package slimeknights.mantle.recipe.helper;

import net.fabricmc.fabric.api.recipe.v1.sync.RecipeSynchronization;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeAccess;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;

import java.util.Collection;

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

  /** Sends recipes using this serializer to clients, so JEI and books can show them */
  public static <S extends RecipeSerializer<?>> S synchronize(S serializer) {
    RecipeSynchronization.synchronizeRecipeSerializer(serializer);
    return serializer;
  }
}
