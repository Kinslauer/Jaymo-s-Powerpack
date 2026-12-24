package slimeknights.tconstruct.library.recipe.tinkerstation.repairing;

import lombok.RequiredArgsConstructor;
import com.jaymostinkering.neo.data.recipes.RecipeOutput;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.crafting.Ingredient;
import slimeknights.mantle.recipe.data.AbstractRecipeBuilder;
import slimeknights.tconstruct.library.modifiers.ModifierHolder;
import slimeknights.tconstruct.library.modifiers.ModifierId;

/**
 * Builds a recipe to repair a tool using a modifier
 * Builder for {@link ModifierRepairTinkerStationRecipe} and {@link ModifierRepairCraftingRecipe}
 */
@RequiredArgsConstructor(staticName = "repair")
public class ModifierRepairRecipeBuilder extends AbstractRecipeBuilder<ModifierRepairRecipeBuilder> {
  private final ModifierId modifier;
  private final Ingredient ingredient;
  private final int repairAmount;

  public static ModifierRepairRecipeBuilder repair(ModifierHolder modifier, Ingredient ingredient, int repairAmount) {
    return repair(modifier.id(), ingredient, repairAmount);
  }

  @Override
  public void save(RecipeOutput output) {
    save(output, modifier.id());
  }

  /** Builds the recipe for the crafting table using a repair kit */
  public ModifierRepairRecipeBuilder buildCraftingTable(RecipeOutput output, Identifier id) {
    output.accept(id, new ModifierRepairCraftingRecipe(modifier, ingredient, repairAmount), buildOptionalAdvancement(output, id, "tinker_station"));
    return this;
  }

  @Override
  public void save(RecipeOutput output, Identifier id) {
    output.accept(id, new ModifierRepairTinkerStationRecipe(id, modifier, ingredient, repairAmount), buildOptionalAdvancement(output, id, "tinker_station"));
  }
}
