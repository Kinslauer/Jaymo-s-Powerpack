package slimeknights.tconstruct.library.recipe.melting;

import com.jaymostinkering.neo.fluids.FluidType;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.material.Fluid;
import com.jaymostinkering.neo.fluids.FluidStack;
import com.jaymostinkering.neo.fluids.capability.IFluidHandler;
import slimeknights.mantle.recipe.ICustomOutputRecipe;
import slimeknights.mantle.registration.object.FluidObject;
import slimeknights.tconstruct.library.recipe.FluidValues;
import slimeknights.tconstruct.library.recipe.TinkerRecipes;
import slimeknights.tconstruct.smeltery.TinkerSmeltery;

/**
 * Common interface for all melting recipes
 */
public interface IMeltingRecipe extends ICustomOutputRecipe<MeltingRecipeInput> {
  /**
   * Gets a new instance of the output stack for this recipe
   * @param inv  Input inventory
   * @return  Output stack
   */
  FluidStack getOutput(MeltingRecipeInput inv);

  /**
   * Gets the minimum temperature to melt this item
   * @param inv  Inventory instance
   * @return  Recipe temperature
   */
  int getTemperature(MeltingRecipeInput inv);

  /**
   * Gets the time this recipe takes in 1/5th second increments. Smeltery updates every 4 ticks
   * @param inv  Inventory instance
   * @return  Recipe time
   */
  int getTime(MeltingRecipeInput inv);

  /**
   * Adds recipe byproducts into the given inventory, used in the foundry, but not all smelteries
   * @param inv      Input inventory
   * @param handler  Fluid handler to fill with the byproduct
   */
  default void handleByproducts(MeltingRecipeInput inv, IFluidHandler handler) {}

  /**
   * Whether the byproducts are part of what the item is made of (a helmet of iron and gold), so every smeltery and melter
   * gets them and not only the foundry
   */
  default boolean byproductsEverywhere() {
    return false;
  }

  /* Recipe data */

  @Override
  default RecipeType<? extends Recipe<MeltingRecipeInput>> getType() {
    return TinkerRecipes.meltingType.get();
  }


  /* Utils */

  double LOG9_2 = 0.31546487678;

  /** Gets the temperature for a fluid */
  static int getTemperature(Fluid fluid) {
    return FluidType.of(fluid).getTemperature() - 300;
  }

  /** Gets the temperature for a fluid */
  static int getTemperature(FluidStack fluid) {
    return fluid.getFluidType().getTemperature(fluid) - 300;
  }

  /** Gets the temperature for a fluid */
  static int getTemperature(FluidObject<?> fluid) {
    return fluid.getType().getTemperature() - 300;
  }

  /**
   * Calculates the temperature for a recipe based on the given temperature and factor
   * @param temperature  Required melting temperature in Celsius
   * @param factor       Multiplier based on material type
   * @return  Time for the recipe in celsius
   */
  static int calcTime(int temperature, float factor) {
    // base formula is temp^(.585), which will produce a time in 1/5th second increments
    return (int)Math.round((Math.pow(temperature + 300, 0.585f) * factor));
  }

  /**
   * Calculates a time factor for the given fluid amount
   * @param amount  Fluid amount
   * @return  Time factor
   */
  static float calcTimeFactor(int amount) {
    return (float)Math.sqrt(amount / (float)FluidValues.INGOT);
  }

  /**
   * Calculates the temperature for a recipe based on the given temperature and factor
   * @param temperature  Required melting temperature
   * @param amount       Amount of relevant fluid
   * @return  Time for the recipe in celsius
   */
  static int calcTimeForAmount(int temperature, int amount) {
    return calcTime(temperature, calcTimeFactor(amount));
  }
}
