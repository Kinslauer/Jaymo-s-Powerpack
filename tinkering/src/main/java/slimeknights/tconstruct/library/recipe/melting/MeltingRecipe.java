package slimeknights.tconstruct.library.recipe.melting;

import net.minecraft.world.item.crafting.Recipe;
import com.jaymostinkering.neo.common.crafting.Ingredients;
import lombok.Getter;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
import com.jaymostinkering.neo.fluids.FluidStack;
import com.jaymostinkering.neo.fluids.capability.IFluidHandler;
import com.jaymostinkering.neo.fluids.capability.IFluidHandler.FluidAction;
import slimeknights.mantle.data.loadable.Loadables;
import slimeknights.mantle.data.loadable.field.LoadableField;
import slimeknights.mantle.data.loadable.primitive.IntLoadable;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.mantle.recipe.helper.FluidOutput;
import slimeknights.mantle.recipe.helper.LoadableRecipeSerializer;
import slimeknights.tconstruct.library.recipe.TinkerRecipes;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

/**
 * Recipe to melt an ingredient into a specific fuel.
 * @see DisplayMeltingRecipe
 */
public class MeltingRecipe implements IMeltingRecipe, IDisplayableMeltingRecipe {
  /* Reusable fields */
  protected static final LoadableField<Ingredient, MeltingRecipe> INPUT = Loadables.ITEM_INGREDIENT_NONEMPTY.requiredField("ingredient", MeltingRecipe::getInput);
  protected static final LoadableField<FluidOutput, MeltingRecipe> OUTPUT = FluidOutput.REQUIRED_LOADABLE.requiredField("result", r -> r.output);
  protected static final LoadableField<Integer, MeltingRecipe> TEMPERATURE = IntLoadable.FROM_ZERO.requiredField("temperature", MeltingRecipe::getTemperature);
  protected static final LoadableField<Integer, MeltingRecipe> TIME = IntLoadable.FROM_ONE.requiredField("time", MeltingRecipe::getTime);
  protected static final LoadableField<List<FluidOutput>, MeltingRecipe> BYPRODUCTS = FluidOutput.REQUIRED_LOADABLE.list(0).defaultField("byproducts", List.of(), r -> r.byproducts);
  /** Loader instance */
  public static final RecordLoadable<MeltingRecipe> LOADER = RecordLoadable.create(LoadableRecipeSerializer.RECIPE_GROUP, INPUT, OUTPUT, TEMPERATURE, TIME, BYPRODUCTS, MeltingRecipe::new);

  @Getter
  protected final String group;
  @Getter
  protected final Ingredient input;
  protected final FluidOutput output;
  @Getter
  protected final int temperature;
  /** Number of "steps" needed to melt this, by default lava increases steps by 1 every 4 ticks (5 a second) */
  @Getter
  protected final int time;
  protected final List<FluidOutput> byproducts;
  protected List<List<FluidStack>> outputWithByproducts;

  public MeltingRecipe(String group, Ingredient input, FluidOutput output, int temperature, int time, List<FluidOutput> byproducts) {
    this.group = group;
    this.input = input;
    this.output = output;
    this.temperature = temperature;
    this.time = time;
    this.byproducts = byproducts;
    MeltingRecipeLookup.addMeltingFluid(input, output, temperature);
  }

  @Override
  public boolean matches(MeltingRecipeInput inv, Level world) {
    return input.test(inv.getItem());
  }

  @Override
  public int getTemperature(MeltingRecipeInput inv) {
    return temperature;
  }

  @Override
  public int getTime(MeltingRecipeInput inv) {
    return time;
  }

  @Override
  public FluidStack getOutput(MeltingRecipeInput inv) {
    return output.copy();
  }

  public NonNullList<Ingredient> getIngredients() {
    return NonNullList.of(Ingredients.EMPTY, input);
  }

  @Override
  public RecipeSerializer<? extends Recipe<MeltingRecipeInput>> getSerializer() {
    return TinkerRecipes.itemMelting.get();
  }

  @Override
  public void handleByproducts(MeltingRecipeInput inv, IFluidHandler handler) {
    // fill byproducts until we run out of space or byproducts
    for (FluidOutput fluid : byproducts) {
      handler.fill(fluid.copy(), FluidAction.EXECUTE);
    }
  }


  /* JEI */

  @Override
  public List<ItemStack> getInputs() {
    return Arrays.asList(Ingredients.getItems(input));
  }

  @Override
  public List<FluidStack> getOutputs() {
    return List.of(output.get());
  }

  /** Gets the recipe output for foundry display in JEI */
  @Override
  public List<List<FluidStack>> getOutputWithByproducts() {
    if (outputWithByproducts == null) {
      outputWithByproducts = Stream.concat(Stream.of(output), byproducts.stream()).map(fluid -> List.of(fluid.get())).toList();
    }
    return outputWithByproducts;
  }
}
