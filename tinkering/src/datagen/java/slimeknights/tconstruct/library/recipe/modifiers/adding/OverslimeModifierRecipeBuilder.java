package slimeknights.tconstruct.library.recipe.modifiers.adding;

import com.jaymostinkering.neo.common.crafting.Ingredients;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.experimental.Accessors;
import com.jaymostinkering.neo.data.recipes.RecipeOutput;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.ItemLike;
import slimeknights.mantle.data.loadable.Loadables;
import slimeknights.mantle.recipe.data.AbstractRecipeBuilder;
import slimeknights.tconstruct.common.TinkerTags;

/**
 * Builder for {@link OverslimeModifierRecipe} and {@link OverslimeCraftingTableRecipe}.
 */
@RequiredArgsConstructor(staticName = "modifier")
public class OverslimeModifierRecipeBuilder extends AbstractRecipeBuilder<OverslimeModifierRecipeBuilder> {
  @Setter @Accessors(chain = true)
  private Ingredient tools = Ingredients.of(TinkerTags.Items.DURABILITY);
  private final Ingredient ingredient;
  private final int restoreAmount;

  /** Creates a new builder for the given item */
  public static OverslimeModifierRecipeBuilder modifier(ItemLike item, int restoreAmount) {
    return modifier(Ingredient.of(item), restoreAmount);
  }

  @Override
  public void save(RecipeOutput output) {
    ItemStack[] stacks = Ingredients.getItems(ingredient);
    if (stacks.length == 0) {
      throw new IllegalStateException("Empty ingredient not allowed");
    }
    save(output, Loadables.ITEM.getKey(stacks[0].getItem()));
  }

  @Override
  public void save(RecipeOutput output, Identifier id) {
    if (ingredient == Ingredients.EMPTY) {
      throw new IllegalStateException("Empty ingredient not allowed");
    }
    output.accept(id, new OverslimeModifierRecipe(tools, ingredient, restoreAmount), buildOptionalAdvancement(output, id, "modifiers"));
  }

  /** Creates a crafting table overslime repair recipe */
  public OverslimeModifierRecipeBuilder saveCrafting(RecipeOutput output, Identifier id) {
    if (ingredient == Ingredients.EMPTY) {
      throw new IllegalStateException("Empty ingredient not allowed");
    }
    output.accept(id, new OverslimeCraftingTableRecipe(tools, ingredient, restoreAmount), buildOptionalAdvancement(output, id, "modifiers"));
    return this;
  }
}
