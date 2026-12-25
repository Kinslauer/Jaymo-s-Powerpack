package slimeknights.tconstruct.library.recipe.tinkerstation.building;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import slimeknights.tconstruct.library.materials.MaterialVariant;
import slimeknights.tconstruct.library.materials.MaterialVariantId;

import java.util.List;
import java.util.Optional;

/** Common methods between {@link ShapelessMaterialsRecipe} and {@link ShapedMaterialsRecipe} */
public interface MaterialsCraftingTableRecipe {
  /** Gets the list of parts on this recipe. May be larger than {@link #getPartCount()}, in which case the extra should be ignored. */
  List<Ingredient> getParts();

  /** Gets the number of parts in this recipe. */
  int getPartCount();

  /** Gets the ingredients in the order they lie in the grid, empty for a blank place. Used by JEI. */
  List<Optional<Ingredient>> getGrid();

  /** Gets the result with no materials set. Used by JEI. */
  ItemStack getPlainResult();

  /** Gets a list of extra materials to add after the parts. */
  List<MaterialVariantId> getExtraMaterials();

  /** Sets the output material for a single output recipe. */
  void setMaterial(ItemStack stack, MaterialVariant material);
}
