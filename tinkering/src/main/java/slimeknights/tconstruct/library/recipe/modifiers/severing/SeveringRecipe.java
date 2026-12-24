package slimeknights.tconstruct.library.recipe.modifiers.severing;

import net.minecraft.world.item.crafting.Recipe;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import slimeknights.mantle.data.loadable.field.LoadableField;
import slimeknights.mantle.data.loadable.primitive.FloatLoadable;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.mantle.recipe.ICustomOutputRecipe;
import slimeknights.mantle.recipe.helper.ItemOutput;
import slimeknights.mantle.recipe.ingredient.EntityIngredient;
import slimeknights.mantle.recipe.input.NoItemInput;
import slimeknights.tconstruct.library.recipe.TinkerRecipes;

/**
 * Recipe to convert an entity into a head or other item for the severing modifier
 */
@RequiredArgsConstructor
public class SeveringRecipe implements ICustomOutputRecipe<NoItemInput> {
  protected static LoadableField<EntityIngredient,SeveringRecipe> ENTITY_FIELD = EntityIngredient.LOADABLE.requiredField("entity", r -> r.ingredient);
  protected static LoadableField<Float,SeveringRecipe> BASE_CHANCE_FIELD = FloatLoadable.PERCENT.defaultField("per_level_chance", 0.05f, true, r -> r.baseChance);
  protected static LoadableField<Float,SeveringRecipe> LOOTING_BONUS_FIELD = FloatLoadable.PERCENT.defaultField("looting_bonus", 0.01f, true, r -> r.lootingBonus);
  /** Loader instance */
  public static final RecordLoadable<SeveringRecipe> LOADER = RecordLoadable.create(
    ENTITY_FIELD,
    ItemOutput.REQUIRED_STACK_LOADABLE.requiredField("result", r -> r.output),
    BASE_CHANCE_FIELD, LOOTING_BONUS_FIELD,
    SeveringRecipe::new);

  @Getter
  protected final EntityIngredient ingredient;
  protected final ItemOutput output;
  protected final float baseChance;
  protected final float lootingBonus;

  /**
   * Checks if the recipe matches the given type
   * @param type  Type
   * @return  True if it matches
   */
  public boolean matches(EntityType<?> type) {
    return ingredient.test(type);
  }

  /** Gets the chance of this recipe. */
  public float getChance(float level, float looting) {
    return level * (baseChance + lootingBonus * looting);
  }

  /**
   * Gets the output for this recipe for display in JEI, needs to be consistent
   * @return  Display output
   */
  public ItemStack getOutput() {
    return output.get();
  }

  /**
   * Gets the output for this recipe, does not need to be consistent (can use randomness) and may be empty
   * @param entity  Entity being melted
   * @return  Item output
   */
  public ItemStack getOutput(Entity entity) {
    return getOutput().copy();
  }

  @Override
  public RecipeSerializer<? extends Recipe<NoItemInput>> getSerializer() {
    return TinkerRecipes.severing.get();
  }

  @Override
  public RecipeType<? extends Recipe<NoItemInput>> getType() {
    return TinkerRecipes.severingType.get();
  }

  /** @deprecated use {@link #matches(EntityType)} */
  @Deprecated
  @Override
  public boolean matches(NoItemInput inv, Level level) {
    return false;
  }
}
