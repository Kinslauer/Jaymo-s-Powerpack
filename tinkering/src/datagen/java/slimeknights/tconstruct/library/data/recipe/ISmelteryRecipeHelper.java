package slimeknights.tconstruct.library.data.recipe;

import com.jaymostinkering.neo.common.crafting.Ingredients;
import com.jaymostinkering.neo.data.recipes.RecipeOutput;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.ItemLike;
import slimeknights.mantle.recipe.helper.FluidOutput;
import slimeknights.mantle.recipe.helper.ItemOutput;
import slimeknights.mantle.registration.object.FluidObject;
import slimeknights.tconstruct.common.registration.object.CastItemObject;
import slimeknights.tconstruct.library.recipe.FluidValues;
import slimeknights.tconstruct.library.recipe.casting.item.ItemCastingRecipeBuilder;
import slimeknights.tconstruct.library.recipe.melting.MeltingRecipeBuilder;
import slimeknights.tconstruct.smeltery.TinkerSmeltery;

import static slimeknights.mantle.Mantle.COMMON;
import static slimeknights.tconstruct.library.recipe.melting.IMeltingRecipe.getTemperature;

/**
 * Recipe helper for methods related to melting and casting
 */
public interface ISmelteryRecipeHelper extends ICastCreationHelper {
  /* Builders for casting and melting from tags */

  /** Creates a smeltery builder for a standard fluid */
  default SmelteryRecipeBuilder fluid(RecipeOutput output, String name, FluidObject<?> fluid) {
    return SmelteryRecipeBuilder.fluid(output, location(name), fluid);
  }

  /** Creates a smeltery builder for a molten fluid */
  default SmelteryRecipeBuilder molten(RecipeOutput output, FluidObject<?> fluid) {
    return fluid(output, fluid.id().getPath().substring("molten_".length()), fluid);
  }


  /* Melting */

  /**
   * Creates a melting recipe with a tag input
   * @param output      Recipe output
   * @param fluid       Fluid to melt into
   * @param temperature Minimum melting temperature
   * @param tagName     Input tag
   * @param factor      Melting factor
   * @param recipePath  Recipe output name
   * @param isOptional  If true, recipe is optional
   */
  default void tagMelting(RecipeOutput output, FluidOutput fluid, int temperature, String tagName, float factor, String recipePath, boolean isOptional) {
    RecipeOutput wrapped = isOptional ? output.withConditions(tagCondition(tagName)) : output;
    MeltingRecipeBuilder.melting(Ingredients.of(getItemTag(COMMON, tagName)), fluid, temperature, factor)
      .save(wrapped, location(recipePath));
  }

  /**
   * Common usage of {@link #tagMelting(RecipeOutput, FluidOutput, int, String, float, String, boolean)}
   * @param output      Recipe output
   * @param fluid       Fluid to melt into
   * @param amount      Fluid output amount
   * @param tagName     Input tag
   * @param factor      Melting factor
   * @param recipePath  Recipe output name
   * @param isOptional  If true, recipe is optional
   */
  default void tagMelting(RecipeOutput output, FluidObject<?> fluid, int amount, String tagName, float factor, String recipePath, boolean isOptional) {
    tagMelting(output, fluid.result(amount), getTemperature(fluid), tagName, factor, recipePath, isOptional);
  }


  /* Casting */

  /**
   * Adds a recipe for casting using a cast
   * @param output    Recipe output
   * @param fluid     Recipe fluid
   * @param amount    Fluid amount
   * @param cast      Cast used
   * @param result    Recipe result
   * @param location  Recipe base
   */
  default void castingWithCast(RecipeOutput output, FluidObject<?> fluid, int amount, CastItemObject cast, ItemOutput result, String location) {
    ItemCastingRecipeBuilder.tableRecipe(result)
      .setFluidAndTime(fluid, amount)
      .setCast(cast.getMultiUseTag(), false)
      .save(output, location(location + "_gold_cast"));
    ItemCastingRecipeBuilder.tableRecipe(result)
      .setFluidAndTime(fluid, amount)
      .setCast(cast.getSingleUseTag(), true)
      .save(output, location(location + "_sand_cast"));
  }

  /**
   * Adds a recipe for casting using a cast
   * @param output    Recipe output
   * @param fluid     Recipe fluid
   * @param amount    Fluid amount
   * @param cast      Cast used
   * @param result    Recipe output
   * @param location  Recipe base
   */
  default void castingWithCast(RecipeOutput output, FluidObject<?> fluid, int amount, CastItemObject cast, ItemLike result, String location) {
    castingWithCast(output, fluid, amount, cast, ItemOutput.fromItem(result), location);
  }

  /**
   * Adds a recipe for casting an item from a tag
   * @param output       Recipe output
   * @param fluid        Input fluid
   * @param amount       Recipe amount
   * @param cast         Cast for recipe
   * @param tagName      Tag for output
   * @param recipeName   Name of the recipe for output
   * @param optional     If true, conditions the recipe on the tag
   */
  default void tagCasting(RecipeOutput output, FluidObject<?> fluid, int amount, CastItemObject cast, String tagName, String recipeName, boolean optional) {
    if (optional) {
      output = output.withConditions(tagCondition(tagName));
    }
    castingWithCast(output, fluid, amount, cast, ItemOutput.fromTag(getItemTag(COMMON, tagName)), recipeName);
  }

  /**
   * Adds a casting recipe using an ingot cast
   * @param output    Recipe output
   * @param fluid     Input fluid
   * @param amount    Recipe amount
   * @param ingot     Ingot output
   * @param location  Recipe base
   */
  default void ingotCasting(RecipeOutput output, FluidObject<?> fluid, int amount, ItemLike ingot, String location) {
    castingWithCast(output, fluid, amount, TinkerSmeltery.ingotCast, ingot, location);
  }

  /**
   * Adds a casting recipe using an ingot cast
   * @param output    Recipe output
   * @param fluid     Input fluid
   * @param ingot     Ingot output
   * @param location  Recipe base
   */
  default void ingotCasting(RecipeOutput output, FluidObject<?> fluid, ItemLike ingot, String location) {
    ingotCasting(output, fluid, FluidValues.INGOT, ingot, location);
  }

  /**
   * Adds a casting recipe using an ingot cast
   * @param output    Recipe output
   * @param fluid     Input fluid
   * @param gem       Gem output
   * @param location  Recipe base
   */
  default void gemCasting(RecipeOutput output, FluidObject<?> fluid, ItemLike gem, String location) {
    castingWithCast(output, fluid, FluidValues.GEM, TinkerSmeltery.gemCast, gem, location);
  }

  /**
   * Adds a casting recipe using a nugget cast
   * @param output    Recipe output
   * @param fluid     Input fluid
   * @param nugget    Nugget output
   * @param location  Recipe base
   */
  default void nuggetCasting(RecipeOutput output, FluidObject<?> fluid, ItemLike nugget, String location) {
    castingWithCast(output, fluid, FluidValues.NUGGET, TinkerSmeltery.nuggetCast, nugget, location);
  }
}
