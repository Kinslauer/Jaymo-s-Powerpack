package slimeknights.mantle.recipe;

import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeBookCategories;
import net.minecraft.world.item.crafting.RecipeBookCategory;
import net.minecraft.world.item.crafting.RecipeInput;
import slimeknights.mantle.util.RegistryHelper;

/**
 * Extension of {@link Recipe} to set some methods that always set.
 * @param <I>  Input type
 */
public interface ICommonRecipe<I extends RecipeInput> extends Recipe<I> {
  /**
   * Gets the result shown in displays such as JEI and books. Recipes in 26.3 have no result getter, so Mantle keeps this one.
   * @param provider  Registry access
   * @return  Result stack, do not modify
   */
  ItemStack getResultItem(HolderLookup.Provider provider);

  @Override
  default ItemStack assemble(I input) {
    return getResultItem(RegistryHelper.BUILTIN_REGISTRY_ACCESS).copy();
  }

  /**
   * Returns true to hide this recipe from the recipe book, as these recipes have no recipe book support.
   * @return  True
   */
  @Override
  default boolean isSpecial() {
    return true;
  }

  @Override
  default boolean showNotification() {
    return false;
  }

  @Override
  default String group() {
    return "";
  }

  @Override
  default PlacementInfo placementInfo() {
    return PlacementInfo.NOT_PLACEABLE;
  }

  @Override
  default RecipeBookCategory recipeBookCategory() {
    return RecipeBookCategories.CRAFTING_MISC;
  }
}
