package slimeknights.tconstruct.plugin.jei.material;

import mezz.jei.api.helpers.IGuiHelper;
import net.minecraft.world.item.crafting.Ingredient;
import slimeknights.tconstruct.library.recipe.tinkerstation.building.ShapelessMaterialsRecipe;


/** Logic to show {@link ShapelessMaterialsRecipe} in JEI */
public class ShapelessMaterialsExtension extends MaterialsCraftingExtension<ShapelessMaterialsRecipe> {
  public ShapelessMaterialsExtension(IGuiHelper helper) {
    super(helper);
  }

  /** Gets the material slots for the given recipe */
  @Override
  protected int[] getMaterialSlots(ShapelessMaterialsRecipe recipe, Ingredient part) {
    // the parts are every ingredient in order, so the part is found in the same place in the real grid
    return new int[] { recipe.getParts().indexOf(part) };
  }
}
