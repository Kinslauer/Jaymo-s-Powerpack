package slimeknights.tconstruct.plugin.jei.material;

import mezz.jei.api.helpers.IGuiHelper;
import net.minecraft.world.item.crafting.Ingredient;
import slimeknights.tconstruct.library.recipe.tinkerstation.building.ShapelessMaterialsRecipe;

import java.util.List;

/** Logic to show {@link ShapelessMaterialsRecipe} in JEI */
public class ShapelessMaterialsExtension extends MaterialsCraftingExtension<ShapelessMaterialsRecipe> {
  public ShapelessMaterialsExtension(IGuiHelper helper) {
    super(helper);
  }

  /** Gets the material slots for the given recipe */
  @Override
  protected int[] getMaterialSlots(ShapelessMaterialsRecipe recipe, Ingredient part) {
    List<Ingredient> ingredients = recipe.getIngredients();
    // map the given part to the index it will show in the real grid
    return new int[] { ingredients.indexOf(part) };
  }
}
