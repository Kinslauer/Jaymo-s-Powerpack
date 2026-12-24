package slimeknights.tconstruct.library.recipe.partbuilder;

import com.jaymostinkering.neo.common.crafting.Ingredients;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import slimeknights.mantle.recipe.ICommonRecipe;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.library.recipe.TinkerRecipes;
import slimeknights.tconstruct.library.recipe.material.IMaterialValue;
import slimeknights.tconstruct.tables.TinkerTables;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/** Common interface for part builder recipes */
public interface IPartBuilderRecipe extends ICommonRecipe<PartBuilderInput> {
  /** Default patterns in a part builder recipe, Forge has cache invalidation for vanilla, so this is fine as long as that persists. TODO: neo no longer has that */
  Ingredient DEFAULT_PATTERNS = Ingredients.of(TinkerTags.Items.DEFAULT_PATTERNS);
  /** Pattern to use for recipes that don't implement the standard pattern behavior */
  Pattern MISSING = Pattern.create(TConstruct.MOD_ID, "missingno");

  /** Gets the pattern needed for this recipe,
   * if there are multiple recipes with the same pattern, they are effectively merged */
  Pattern getPattern();

  /** Gets a stream of all patterns matching this recipe, allows one recipe to match on multiple patterns */
  default Stream<Pattern> getPatterns(PartBuilderInput inv) {
    return Stream.of(getPattern());
  }

  /**
   * Gets the number of material needed for this recipe
   * @return  Material amount
   */
  int getCost();

  /** If true, allows crafting despite the material being uncraftable. */
  default boolean allowUncraftable() {
    return false;
  }

  /**
   * Checks if the recipe can possibly match. Should treat empty input as a match, and does not need to check sizes
   * @param inv  Inventory instance
   * @return  True if the recipe matches the given pattern
   */
  boolean partialMatch(PartBuilderInput inv);

  /**
   * Gets the number of material items consumed by this recipe
   * @param inv  Crafting inventory
   * @return  Number of items consumed
   */
  default int getItemsUsed(PartBuilderInput inv) {
    return Optional.ofNullable(inv.getMaterial())
                   .map(mat -> mat.getItemsUsed(getCost()))
                   .orElse(1);
  }

  /** Assembles the result with the given pattern */
  default ItemStack assemble(PartBuilderInput inv, HolderLookup.Provider access, Pattern pattern) {
    return assemble(inv);
  }

  /* Recipe data */

  @Override
  default RecipeType<? extends Recipe<PartBuilderInput>> getType() {
    return TinkerRecipes.partBuilderType.get();
  }


  /** Gets the leftover from performing this recipe */
  default ItemStack getLeftover(PartBuilderInput inventoryWrapper, Pattern pattern) {
    IMaterialValue recipe = inventoryWrapper.getMaterial();
    if (recipe != null) {
      return recipe.getLeftover(getCost());
    }
    return ItemStack.EMPTY;
  }

  /** Gets the title to display on the part builder panel. If null, displays default info */
  @Nullable
  default Component getTitle() {
    return null;
  }

  /** Gets the text to display on the part builder screen */
  default List<Component> getText(PartBuilderInput inv) {
    return List.of();
  }
}
