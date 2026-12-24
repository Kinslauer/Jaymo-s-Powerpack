package slimeknights.tconstruct.library.data.recipe;

import com.jaymostinkering.neo.common.crafting.Ingredients;
import com.jaymostinkering.neo.data.recipes.RecipeOutput;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;
import com.jaymostinkering.neo.common.Tags;
import slimeknights.mantle.recipe.data.IRecipeHelper;
import slimeknights.mantle.recipe.helper.ItemOutput;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.common.registration.object.CastItemObject;
import slimeknights.tconstruct.fluids.TinkerFluids;
import slimeknights.tconstruct.library.recipe.FluidValues;
import slimeknights.tconstruct.library.recipe.casting.item.ItemCastingRecipeBuilder;
import slimeknights.tconstruct.library.recipe.molding.MoldingRecipeBuilder;
import slimeknights.tconstruct.library.recipe.partbuilder.ItemPartRecipeBuilder;

/**
 * Shared methods between {@link ISmelteryRecipeHelper} and {@link IToolRecipeHelper}
 */
public interface ICastCreationHelper extends IRecipeHelper {
  Identifier SAND_CAST_KEY = TConstruct.getResource("sand_cast");

  /* Cast creation */

  /**
   * Adds recipe to create a cast
   * @param output   Recipe output
   * @param input     Item consumed to create cast
   * @param cast      Produced cast
   * @param folder    Output folder
   */
  default void castCreation(RecipeOutput output, TagKey<Item> input, CastItemObject cast, String folder) {
    castCreation(output, Ingredients.of(input), cast, folder, input.location().getPath());
  }

  /**
   * Adds recipe to create a cast
   * @param output    Recipe output
   * @param input     Item consumed to create cast
   * @param cast      Produced cast
   * @param folder    Output folder
   * @param name      Cast name
   */
  default void castCreation(RecipeOutput output, Ingredient input, CastItemObject cast, String folder, String name) {
    ItemCastingRecipeBuilder.tableRecipe(cast)
      .setFluidAndTime(TinkerFluids.moltenGold, FluidValues.INGOT)
      .setCast(input, true)
      .setSwitchSlots()
      .save(output, location(folder + "gold/" + name));
    // make sand casts via molding in the casting table
    MoldingRecipeBuilder.moldingTable(cast.getSand())
      .material(TinkerTags.Items.SAND_CASTS)
      .pattern(input, false)
      .save(output, location(folder + "sand/molding/" + name));
    MoldingRecipeBuilder.moldingTable(cast.getRedSand())
      .material(TinkerTags.Items.RED_SAND_CASTS)
      .pattern(input, false)
      .save(output, location(folder + "red_sand/molding/" + name));
    // make sand casts in the part builder
    Identifier pattern = cast.getName();
    ItemPartRecipeBuilder.item(pattern, ItemOutput.fromItem(cast.getSand()))
      .setTitleKey(SAND_CAST_KEY)
      .setPatternItem(Ingredients.of(TinkerTags.Items.SAND_CASTS))
      .save(output, location(folder + "sand/builder_cast/" + name));
    ItemPartRecipeBuilder.item(pattern, ItemOutput.fromItem(cast.getRedSand()))
      .setTitleKey(SAND_CAST_KEY)
      .setPatternItem(Ingredients.of(TinkerTags.Items.RED_SAND_CASTS))
      .save(output, location(folder + "red_sand/builder_cast/" + name));
    ItemPartRecipeBuilder.item(pattern, ItemOutput.fromItem(cast.getSand(), 4))
      .setTitleKey(SAND_CAST_KEY)
      .setPatternItem(Ingredients.of(Tags.Items.SANDS_COLORLESS))
      .save(output, location(folder + "sand/builder_block/" + name));
    ItemPartRecipeBuilder.item(pattern, ItemOutput.fromItem(cast.getRedSand(), 4))
      .setTitleKey(SAND_CAST_KEY)
      .setPatternItem(Ingredients.of(Tags.Items.SANDS_RED))
      .save(output, location(folder + "red_sand/builder_block/" + name));
  }
}
