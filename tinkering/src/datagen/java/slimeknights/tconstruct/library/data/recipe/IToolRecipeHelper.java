package slimeknights.tconstruct.library.data.recipe;

import com.jaymostinkering.neo.common.crafting.Ingredients;
import com.jaymostinkering.neo.data.recipes.RecipeOutput;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.ItemLike;
import com.jaymostinkering.neo.common.crafting.CompoundIngredient;
import slimeknights.mantle.recipe.helper.ItemOutput;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.common.registration.object.CastItemObject;
import slimeknights.tconstruct.library.materials.stats.MaterialStatsId;
import slimeknights.tconstruct.library.recipe.casting.material.CompositeCastingRecipeBuilder;
import slimeknights.tconstruct.library.recipe.casting.material.MaterialCastingRecipeBuilder;
import slimeknights.tconstruct.library.recipe.ingredient.MaterialIngredient;
import slimeknights.tconstruct.library.recipe.partbuilder.ItemPartRecipeBuilder;
import slimeknights.tconstruct.library.recipe.partbuilder.MaterialPartRecipeBuilder;
import slimeknights.tconstruct.library.recipe.tinkerstation.building.ToolBuildingRecipeBuilder;
import slimeknights.tconstruct.library.tools.item.IModifiable;
import slimeknights.tconstruct.library.tools.part.IMaterialItem;
import slimeknights.tconstruct.tools.data.material.MaterialIds;

import javax.annotation.Nullable;
import java.util.function.Supplier;

/**
 * Interface for tool and part crafting recipes
 */
public interface IToolRecipeHelper extends ICastCreationHelper {
  /**
   * Registers recipe for tool building
   * @param output   Recipe output
   * @param tool     Tool
   * @param folder   Folder for recipe
   */
  default void toolBuilding(RecipeOutput output, IModifiable tool, String folder) {
    ToolBuildingRecipeBuilder.toolBuildingRecipe(tool).save(output, prefix(id(tool), folder));
  }

  /**
   * Registers recipe for tool building
   * @param output     Recipe output
   * @param tool       Tool
   * @param folder     Folder for recipe
   * @param layoutSlot StationLayoutSlot id
   */
  default void toolBuilding(RecipeOutput output, IModifiable tool, String folder, Identifier layoutSlot) {
    ToolBuildingRecipeBuilder.toolBuildingRecipe(tool)
      .layoutSlot(layoutSlot)
      .save(output, prefix(id(tool), folder));
  }

  /**
   * Registers recipe for tool building
   * @param output   Recipe output
   * @param tool     Tool supplier
   * @param folder   Folder for recipe
   */
  default void toolBuilding(RecipeOutput output, Supplier<? extends IModifiable> tool, String folder) {
    toolBuilding(output, tool.get(), folder);
  }

  /**
   * Adds part casting recipes for using a part. Does not add part builder recipes or cast creation recipes
   * @param output   Recipe output
   * @param part     Part to be crafted
   * @param cast     Part cast
   * @param cost     Part cost
   * @param partFolder   Folder for recipes
   */
  default void partCasting(RecipeOutput output, IMaterialItem part, CastItemObject cast, int cost, String partFolder) {
    String name = id(part).getPath();
    String castingFolder = partFolder + "casting/";
    MaterialCastingRecipeBuilder.tableRecipe(part)
      .setItemCost(cost)
      .setCast(cast.getMultiUseTag(), false)
      .save(output, location(castingFolder + name + "_gold_cast"));
    MaterialCastingRecipeBuilder.tableRecipe(part)
      .setItemCost(cost)
      .setCast(cast.getSingleUseTag(), true)
      .save(output, location(castingFolder + name + "_sand_cast"));
    CompositeCastingRecipeBuilder.table(part, cost)
      .save(output, location(castingFolder + name + "_composite"));
  }

  /**
   * Adds cast creation and casting recipes for using a part. Does not add part builder recipes.
   * @param output   Recipe output
   * @param part     Part to be crafted
   * @param cast     Part cast
   * @param cost     Part cost
   * @param partFolder   Folder for recipes
   * @param castFolder   Folder for cast creation recipes
   */
  default void partCasting(RecipeOutput output, IMaterialItem part, CastItemObject cast, int cost, String partFolder, String castFolder) {
    // Material Casting
    partCasting(output, part, cast, cost, partFolder);
    // Cast Casting
    castCreation(output, MaterialIngredient.of(part), cast, castFolder, id(part).getPath());
  }

  /**
   * Adds recipes for a part with no cast item
   * @param output               Recipe output
   * @param part                 Part to be crafted
   * @param cost                 Part cost
   * @param castingStatConflict  If nonnull, disallows casting if a material matching this fluid and stat type can be casted. Prevents conflicts with tool casting
   * @param partFolder   Folder for recipes
   */
  default void uncastablePart(RecipeOutput output, IMaterialItem part, int cost, @Nullable MaterialStatsId castingStatConflict, String partFolder) {
    Identifier id = id(part);
    MaterialPartRecipeBuilder.part(part)
      .setPattern(id)
      .setPatternItem(Ingredients.of(TinkerTags.Items.DEFAULT_PATTERNS))
      .setCost(cost)
      .save(output, location(partFolder + "builder/" + id.getPath()));
    CompositeCastingRecipeBuilder.table(part, cost)
      .castingStatConflict(castingStatConflict)
      .save(output, location(partFolder + "casting/" + id.getPath() + "_composite"));
  }

  /**
   * Adds cast creation and casting recipes for using a part with a dummy part for the part builder
   * @param output     Recipe output
   * @param part       Part to be crafted
   * @param dummyPart  Dummy item used for creating casts, made in the part builder
   * @param cast       Part cast
   * @param cost       Part cost
   * @param partFolder   Folder for recipes
   * @param castFolder   Folder for cast creation recipes
   */
  default void partWithDummy(RecipeOutput output, IMaterialItem part, ItemLike dummyPart, CastItemObject cast, int cost, String partFolder, String castFolder) {
    // Material Casting
    partCasting(output, part, cast, cost, partFolder);
    // Cast Casting
    castCreation(output, CompoundIngredient.of(Ingredient.of(dummyPart), MaterialIngredient.of(part)), cast, castFolder, id(part).getPath());
    // dummy part builder recipe
    ItemPartRecipeBuilder.item(cast.getName(), ItemOutput.fromItem(dummyPart))
      .material(MaterialIds.rock, cost)
      .setPatternItem(CompoundIngredient.of(Ingredients.of(TinkerTags.Items.DEFAULT_PATTERNS), Ingredients.of(cast.get())))
      .save(output, location(partFolder + "builder/" + cast.getName().getPath()));
  }

  /**
   * Adds cast creation, casting, and part builder recipes for a material item
   * @param output   Recipe output
   * @param part     Part to be crafted
   * @param cast     Part cast
   * @param cost     Part cost
   * @param partFolder   Folder for recipes
   */
  default void partRecipes(RecipeOutput output, IMaterialItem part, CastItemObject cast, int cost, String partFolder, String castFolder) {
    Identifier id = id(part);
    // Part Builder
    MaterialPartRecipeBuilder.part(part)
      .setPattern(id)
      .setPatternItem(CompoundIngredient.of(Ingredients.of(TinkerTags.Items.DEFAULT_PATTERNS), Ingredients.of(cast.get())))
      .setCost(cost)
      .save(output, location(partFolder + "builder/" + id.getPath()));
    // casting
    partCasting(output, part, cast, cost, partFolder, castFolder);
  }

  /**
   * Adds a recipe to craft a material item
   * @param output   Recipe output
   * @param part     Part to be crafted
   * @param cast     Part cast
   * @param cost     Part cost
   * @param partFolder   Folder for recipes
   */
  default void partRecipes(RecipeOutput output, Supplier<? extends IMaterialItem> part, CastItemObject cast, int cost, String partFolder, String castFolder) {
    partRecipes(output, part.get(), cast, cost, partFolder, castFolder);
  }
}
