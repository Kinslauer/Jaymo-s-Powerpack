package slimeknights.tconstruct.library.recipe.tinkerstation;

import slimeknights.mantle.util.RegistryHelper;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import slimeknights.mantle.recipe.ICommonRecipe;
import slimeknights.tconstruct.library.recipe.RecipeResult;
import slimeknights.tconstruct.library.recipe.TinkerRecipes;
import slimeknights.tconstruct.library.tools.stack.LazyToolStack;

/**
 * Main interface for all recipes in the Tinker Station
 */
public interface ITinkerStationRecipe extends ICommonRecipe<TinkerStationRecipeInput> {
  /** Max number of tools in the tinker station slot, if the stack size is larger than this, only some of the tool is consumed */
  int DEFAULT_TOOL_STACK_SIZE = 16;

  /* Recipe data */

  @Override
  default RecipeType<? extends Recipe<TinkerStationRecipeInput>> getType() {
    return TinkerRecipes.tinkerStationType.get();
  }

  /** If true, this recipe matches the given inputs, ignoring current tool state */
  @Override
  boolean matches(TinkerStationRecipeInput inv, Level world);

  /**
   * Gets the recipe result, or an object containing an error message if the recipe matches but cannot be applied.
   * @return Validated result
   */
  RecipeResult<LazyToolStack> getValidatedResult(TinkerStationRecipeInput inv, HolderLookup.Provider registries);

  /** Gets the number to shrink the tool slot by, perfectly valid for this to be higher than the contained number of tools */
  default int shrinkToolSlotBy() {
    return DEFAULT_TOOL_STACK_SIZE;
  }

  /** Gets the number to shrink the tool slot by, perfectly valid for this to be higher than the contained number of tools */
  default int shrinkToolSlotBy(LazyToolStack result, TinkerStationRecipeInput inv) {
    return shrinkToolSlotBy();
  }

  /**
   * Updates the input stacks upon crafting this recipe
   * @param result  Result from {@link #assemble(TinkerStationRecipeInput, HolderLookup.Provider)}. Generally should not be modified.
   * @param inv     Inventory instance to modify inputs
   * @param isServer  If true, this is on the serverside. Use to handle randomness, {@link TinkerStationRecipeInput.Mutable#giveItem(ItemStack)} should handle being called serverside only
   */
  default void updateInputs(LazyToolStack result, TinkerStationRecipeInput.Mutable inv, boolean isServer) {
    // shrink all stacks by 1
    for (int index = 0; index < inv.getInputCount(); index++) {
      inv.shrinkInput(index, 1);
    }
  }


  /* Deprecated */

  /** @deprecated use {@link #getValidatedResult(TinkerStationRecipeInput, HolderLookup.Provider)} */
  @Deprecated
  @Override
  default ItemStack getResultItem(HolderLookup.Provider registries) {
    return ItemStack.EMPTY;
  }

  /** @deprecated use {@link #getValidatedResult(TinkerStationRecipeInput, HolderLookup.Provider)} */
  @Deprecated
  @Override
  default ItemStack assemble(TinkerStationRecipeInput inv) {
    HolderLookup.Provider registries = RegistryHelper.BUILTIN_REGISTRY_ACCESS;
    return getResultItem(registries).copy();
  }

  /** @deprecated use {@link #updateInputs(LazyToolStack, TinkerStationRecipeInput.Mutable, boolean)} */
  @Override
  @Deprecated
  default NonNullList<ItemStack> getRemainingItems(TinkerStationRecipeInput inv) {
    return NonNullList.of(ItemStack.EMPTY);
  }
}
