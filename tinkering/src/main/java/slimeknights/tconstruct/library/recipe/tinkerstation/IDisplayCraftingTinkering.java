package slimeknights.tconstruct.library.recipe.tinkerstation;

import net.minecraft.world.item.crafting.PlacementInfo;
import slimeknights.mantle.util.RegistryHelper;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Interface for tool modifications that should show in the crafting recipe category in JEI.
 * Generally implemented on a crafting recipe, but may be used for dynamic recipes.
 * If you wish to use {@link #isFiltered()} or {@link #showUnfocused()} in the crafting table, this must not be implemented on the recipe, and instead returned from {@link slimeknights.tconstruct.library.recipe.display.VanillaFilteredRecipe}.
 */
public interface IDisplayCraftingTinkering extends IDisplayToolTinkering, CraftingRecipe {
  /** Gets the source ID for JEI. If null, uses the recipe ID. */
  @Nullable
  default Identifier getParent() {
    return null;
  }

  /** Gets the tooltip for the information icon in the crafting table tab. By default, calls {@link #getTitle()} and {@link #getTooltip()}, but can be overridden to return separate strings. */
  default List<Component> getInformation() {
    return List.of(getTitle(), getTooltip());
  }


  /* Implement crafting table methods, probably no need to override. */

  @Override
  default boolean isSpecial() {
    // ensure standard JEI skips this recipe
    return true;
  }



  /* Implement various methods that don't matter. Can always be overridden on an actual crafting recipe. */

  @Override
  default CraftingBookCategory category() {
    return CraftingBookCategory.MISC;
  }

  @Override
  default boolean matches(CraftingInput input, Level pLevel) {
    return false;
  }

  @Override
  default ItemStack assemble(CraftingInput input) {
    return ItemStack.EMPTY;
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
  default RecipeSerializer<? extends CraftingRecipe> getSerializer() {
    throw new UnsupportedOperationException();
  }
}
