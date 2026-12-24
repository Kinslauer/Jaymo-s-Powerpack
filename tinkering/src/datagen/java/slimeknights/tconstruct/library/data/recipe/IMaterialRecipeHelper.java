package slimeknights.tconstruct.library.data.recipe;

import com.jaymostinkering.neo.common.crafting.Ingredients;
import com.jaymostinkering.neo.data.recipes.RecipeOutput;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.material.Fluid;
import com.jaymostinkering.neo.common.conditions.IConditionBuilder;
import slimeknights.mantle.recipe.data.IRecipeHelper;
import slimeknights.mantle.recipe.helper.ItemOutput;
import slimeknights.mantle.registration.object.FluidObject;
import slimeknights.tconstruct.library.materials.MaterialId;
import slimeknights.tconstruct.library.materials.MaterialVariantId;
import slimeknights.tconstruct.library.recipe.FluidValues;
import slimeknights.tconstruct.library.recipe.casting.material.MaterialFluidRecipeBuilder;
import slimeknights.tconstruct.library.recipe.material.MaterialRecipeBuilder;
import slimeknights.tconstruct.library.recipe.melting.MaterialMeltingRecipeBuilder;

import javax.annotation.Nullable;

import static slimeknights.mantle.Mantle.COMMON;

/**
 * Interface for adding recipes for tool materials
 */
public interface IMaterialRecipeHelper extends IRecipeHelper, IConditionBuilder {
  /**
   * Registers a material recipe
   * @param output    Recipe output
   * @param material  Material ID
   * @param input     Recipe input
   * @param value     Material value
   * @param needed    Number of items needed
   * @param saveName  Material save name
   */
  default void materialRecipe(RecipeOutput output, MaterialVariantId material, Ingredient input, int value, int needed, String saveName) {
    materialRecipe(output, material, input, value, needed, null, saveName);
  }

  /**
   * Registers a material recipe
   * @param output    Recipe output
   * @param material  Material ID
   * @param input     Recipe input
   * @param value     Material value
   * @param needed    Number of items needed
   * @param saveName  Material save name
   */
  default void materialRecipe(RecipeOutput output, MaterialVariantId material, Ingredient input, int value, int needed, @Nullable ItemOutput leftover, String saveName) {
    MaterialRecipeBuilder builder = MaterialRecipeBuilder.materialRecipe(material)
      .setIngredient(input)
      .setValue(value)
      .setNeeded(needed);
    if (leftover != null) {
      builder.setLeftover(leftover);
    }
    builder.save(output, location(saveName));
  }

  /**
   * Register ingots, nuggets, and blocks for a metal material
   * @param output    Recipe output
   * @param material  Material
   * @param name      Material name
   */
  default void metalMaterialRecipe(RecipeOutput output, MaterialVariantId material, String folder, String name, boolean optional) {
    RecipeOutput wrapped = optional ? output.withConditions(tagCondition("ingots/" + name)) : output;
    String matName = material.getLocation('/').getPath();
    // ingot
    TagKey<Item> ingotTag = getItemTag(COMMON, "ingots/" + name);
    materialRecipe(wrapped, material, Ingredients.of(ingotTag), 1, 1, folder + matName + "/ingot");
    // nugget
    wrapped = optional ? output.withConditions(tagCondition("nuggets/" + name)) : output;
    materialRecipe(wrapped, material, Ingredients.of(getItemTag(COMMON, "nuggets/" + name)), 1, 9, folder + matName + "/nugget");
    // block
    wrapped = optional ? output.withConditions(tagCondition("storage_blocks/" + name)) : output;
    materialRecipe(wrapped, material, Ingredients.of(getItemTag(COMMON, "storage_blocks/" + name)), 9, 1, ItemOutput.fromTag(ingotTag), folder + matName + "/block");
  }

  /** Adds recipes to melt a material */
  default void materialMelting(RecipeOutput output, MaterialVariantId material, Fluid fluid, int fluidAmount, String folder) {
    MaterialMeltingRecipeBuilder.material(material, fluid, fluidAmount)
      .save(output, location(folder + "melting/" + material.getLocation('_').getPath()));
  }

  /** Adds recipes to melt a material */
  default void materialMelting(RecipeOutput output, MaterialVariantId material, FluidObject<?> fluid, int fluidAmount, String folder) {
    MaterialMeltingRecipeBuilder.material(material, fluid, fluidAmount)
      .save(output, location(folder + "melting/" + material.getLocation('_').getPath()));
  }

  /** Adds recipes to melt and cast a material */
  default void materialMeltingCasting(RecipeOutput output, MaterialVariantId material, FluidObject<?> fluid, int fluidAmount, String folder) {
    MaterialFluidRecipeBuilder.material(material)
      .setFluidAndTemp(fluid, fluidAmount)
      .save(output, location(folder + "casting/" + material.getLocation('_').getPath()));
    materialMelting(output, material, fluid, fluidAmount, folder);
  }

  /** Adds recipes to melt and cast a compat material of ingot size */
  default void materialMeltingCasting(RecipeOutput output, MaterialVariantId material, FluidObject<?> fluid, String folder) {
    materialMeltingCasting(output, material, fluid, FluidValues.INGOT, folder);
  }

  /** Adds recipes to melt and cast a compat material of ingot size with a second tag allowed to make the material exist */
  default void compatMeltingCasting(RecipeOutput output, MaterialId material, FluidObject<?> fluid, String altTag, String folder) {
    materialMeltingCasting(output.withConditions(or(tagCondition("ingots/" + material.getPath()), tagCondition("ingots/" + altTag))), material, fluid, folder);
  }

  /** Adds recipes to melt and cast a material of ingot size */
  default void compatMeltingCasting(RecipeOutput output, MaterialId material, FluidObject<?> fluid, String folder) {
    materialMeltingCasting(output.withConditions(tagCondition("ingots/" + material.getPath())), material, fluid, folder);
  }

  /** Adds recipes to melt and cast a material of ingot size */
  default void materialMeltingComposite(RecipeOutput output, MaterialVariantId input, MaterialVariantId result, FluidObject<?> fluid, int amount, String folder) {
    materialMelting(output, result, fluid, amount, folder);
    materialComposite(output, input, result, fluid, amount, folder);
  }

  /** Adds recipes to melt and cast a material of ingot size */
  default void materialComposite(RecipeOutput output, MaterialVariantId input, MaterialVariantId result, FluidObject<?> fluid, int amount, String folder, String name) {
    MaterialFluidRecipeBuilder.material(result)
      .setInputId(input)
      .setFluidAndTemp(fluid, amount)
      .save(output, location(folder + "composite/" + name));
  }

  /** Adds recipes to melt and cast a material of ingot size */
  default void materialComposite(RecipeOutput output, MaterialVariantId input, MaterialVariantId result, FluidObject<?> fluid, int amount, String folder) {
    materialComposite(output, input, result, fluid, amount, folder, result.getLocation('_').getPath());
  }
}
