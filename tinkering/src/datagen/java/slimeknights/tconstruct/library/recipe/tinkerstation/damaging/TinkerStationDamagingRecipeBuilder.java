package slimeknights.tconstruct.library.recipe.tinkerstation.damaging;

import com.jaymostinkering.neo.common.crafting.Ingredients;
import lombok.RequiredArgsConstructor;
import net.minecraft.core.registries.BuiltInRegistries;
import com.jaymostinkering.neo.data.recipes.RecipeOutput;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import slimeknights.mantle.recipe.data.AbstractRecipeBuilder;

/** Builder for tinker station damaging recipes */
@RequiredArgsConstructor(staticName = "damage")
public class TinkerStationDamagingRecipeBuilder extends AbstractRecipeBuilder<TinkerStationDamagingRecipeBuilder> {
  private final Ingredient ingredient;
  private final int damageAmount;

  @Override
  public void save(RecipeOutput output) {
    ItemStack[] stacks = Ingredients.getItems(ingredient);
    if (stacks.length == 0) {
      throw new IllegalStateException("Empty ingredient not allowed");
    }
    save(output, BuiltInRegistries.ITEM.getKey(stacks[0].getItem()));
  }

  @Override
  public void save(RecipeOutput output, Identifier id) {
    if (ingredient == Ingredients.EMPTY) {
      throw new IllegalStateException("Empty ingredient not allowed");
    }
    output.accept(id, new TinkerStationDamagingRecipe(ingredient, damageAmount), buildOptionalAdvancement(output, id, "tinker_station"));
  }
}
