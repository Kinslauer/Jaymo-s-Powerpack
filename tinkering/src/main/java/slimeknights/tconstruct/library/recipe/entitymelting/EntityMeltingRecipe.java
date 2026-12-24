package slimeknights.tconstruct.library.recipe.entitymelting;

import net.minecraft.world.item.crafting.Recipe;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import com.jaymostinkering.neo.fluids.FluidStack;
import slimeknights.mantle.data.loadable.primitive.IntLoadable;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.mantle.recipe.ICustomOutputRecipe;
import slimeknights.mantle.recipe.helper.FluidOutput;
import slimeknights.mantle.recipe.ingredient.EntityIngredient;
import slimeknights.mantle.recipe.input.NoItemInput;
import slimeknights.tconstruct.library.recipe.TinkerRecipes;

import java.util.Collection;

/**
 * Recipe to melt an entity into a fluid
 */
@RequiredArgsConstructor
public class EntityMeltingRecipe implements ICustomOutputRecipe<NoItemInput> {
  public static final RecordLoadable<EntityMeltingRecipe> LOADER = RecordLoadable.create(
    EntityIngredient.LOADABLE.requiredField("entity", r -> r.ingredient),
    FluidOutput.REQUIRED_LOADABLE.requiredField("result", r -> r.output),
    IntLoadable.FROM_ONE.defaultField("damage", 2, true, r -> r.damage),
    EntityMeltingRecipe::new);

  @Getter
  private final EntityIngredient ingredient;
  private final FluidOutput output;
  @Getter
  private final int damage;

  /**
   * Checks if the recipe matches the given type
   * @param type  Type
   * @return  True if it matches
   */
  public boolean matches(EntityType<?> type) {
    return ingredient.test(type);
  }

  /** Gets the non-entity sensitive recipe result */
  public FluidStack getOutput() {
    return output.get();
  }

  /**
   * Gets the output for this recipe
   * @param entity  Entity being melted
   * @return  Fluid output
   */
  public FluidStack getOutput(LivingEntity entity) {
    return output.copy();
  }

  /**
   * Gets a collection of inputs for filtering in JEI
   * @return  Collection of types
   */
  public Collection<EntityType<?>> getInputs() {
    return ingredient.getTypes();
  }

  @Override
  public RecipeSerializer<? extends Recipe<NoItemInput>> getSerializer() {
    return TinkerRecipes.entityMelting.get();
  }

  @Override
  public RecipeType<? extends Recipe<NoItemInput>> getType() {
    return TinkerRecipes.entityMeltingType.get();
  }

  /** @deprecated use {@link #matches(EntityType)}*/
  @Deprecated
  @Override
  public boolean matches(NoItemInput inv, Level worldIn) {
    return false;
  }
}
