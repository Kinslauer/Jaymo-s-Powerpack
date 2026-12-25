package slimeknights.tconstruct.plugin.jei.material;

import mezz.jei.api.helpers.IGuiHelper;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import slimeknights.tconstruct.library.recipe.tinkerstation.building.ShapedMaterialsRecipe;

import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

/** Logic to show {@link ShapedMaterialsRecipe} in JEI */
public class ShapedMaterialsExtension extends MaterialsCraftingExtension<ShapedMaterialsRecipe> {
  public ShapedMaterialsExtension(IGuiHelper helper) {
    super(helper);
  }

  @Override
  protected int[] getMaterialSlots(ShapedMaterialsRecipe recipe, Ingredient part) {
    List<Optional<Ingredient>> inputs = recipe.getGrid();
    return IntStream.range(0, inputs.size()).filter(i -> inputs.get(i).orElse(null) == part).toArray();
  }


  @Override
  public int getWidth(RecipeHolder<ShapedMaterialsRecipe> recipe) {
    return recipe.value().getWidth();
  }

  @Override
  public int getHeight(RecipeHolder<ShapedMaterialsRecipe> recipe) {
    return recipe.value().getHeight();
  }
}
