package slimeknights.tconstruct.plugin.jei.casting;

import lombok.Getter;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.fabric.ingredients.fluids.IJeiFluidIngredient;
import mezz.jei.api.ingredients.IIngredientHelper;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.ingredients.ITypedIngredient;
import com.jaymostinkering.client.jei.JeiFluids;
import mezz.jei.api.recipe.advanced.ISimpleRecipeManagerPlugin;
import mezz.jei.api.runtime.IIngredientManager;
import net.minecraft.world.item.ItemStack;
import com.jaymostinkering.neo.fluids.FluidStack;
import slimeknights.mantle.recipe.NamedRecipe;
import slimeknights.tconstruct.library.recipe.casting.IDisplayableCastingRecipe;
import slimeknights.tconstruct.library.recipe.display.FilteredRecipe;
import slimeknights.tconstruct.plugin.jei.util.manager.FluidRecipeCache;
import slimeknights.tconstruct.plugin.jei.util.manager.ItemRecipeCache;

import java.util.List;

/** Plugin handling filterable casting recipes. */
public class CastingRecipeManager implements ISimpleRecipeManagerPlugin<NamedRecipe<IDisplayableCastingRecipe>> {
  @Getter
  private final List<NamedRecipe<IDisplayableCastingRecipe>> allRecipes;
  private final ItemRecipeCache<IDisplayableCastingRecipe> inputItemCache, outputItemCache;
  private final FluidRecipeCache<IDisplayableCastingRecipe> fluidCache;

  public CastingRecipeManager(IIngredientManager ingredientManager, List<NamedRecipe<IDisplayableCastingRecipe>> recipes) {
    this.allRecipes = FilteredRecipe.alwaysVisible(recipes);
    IIngredientHelper<ItemStack> itemHelper = ingredientManager.getIngredientHelper(VanillaTypes.ITEM_STACK);
    IIngredientHelper<IJeiFluidIngredient> fluidHelper = ingredientManager.getIngredientHelper(JeiFluids.TYPE);
    inputItemCache = new ItemRecipeCache<>(itemHelper, recipes, false);
    outputItemCache = new ItemRecipeCache<>(itemHelper, recipes, true);
    fluidCache = new FluidRecipeCache<>(fluidHelper, recipes, false);
  }

  @Override
  public boolean isHandledInput(ITypedIngredient<?> input) {
    IIngredientType<?> type = input.getType();
    return type == VanillaTypes.ITEM_STACK || type == JeiFluids.TYPE;
  }

  @Override
  public boolean isHandledOutput(ITypedIngredient<?> output) {
    return output.getType() == VanillaTypes.ITEM_STACK;
  }

  @Override
  public List<NamedRecipe<IDisplayableCastingRecipe>> getRecipesForInput(ITypedIngredient<?> input) {
    ITypedIngredient<ItemStack> item = input.cast(VanillaTypes.ITEM_STACK);
    if (item != null) {
      return inputItemCache.filterRecipes(item.getIngredient());
    }
    FluidStack fluid = JeiFluids.stack(input);
    if (!fluid.isEmpty()) {
      return fluidCache.filterRecipes(fluid);
    }
    return List.of();
  }

  @Override
  public List<NamedRecipe<IDisplayableCastingRecipe>> getRecipesForOutput(ITypedIngredient<?> output) {
    ITypedIngredient<ItemStack> item = output.cast(VanillaTypes.ITEM_STACK);
    if (item != null) {
      return outputItemCache.filterRecipes(item.getIngredient());
    }
    return List.of();
  }
}
