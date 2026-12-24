package slimeknights.tconstruct.library.recipe.fuel;

import net.minecraft.world.item.crafting.Recipe;
import lombok.Getter;
import lombok.ToString;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import com.jaymostinkering.neo.fluids.FluidStack;
import slimeknights.mantle.data.loadable.primitive.IntLoadable;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.mantle.recipe.ICustomOutputRecipe;
import slimeknights.tconstruct.library.json.FluidStackSet;
import slimeknights.tconstruct.library.recipe.SingleFluidInput;
import slimeknights.tconstruct.library.recipe.TinkerRecipes;
import slimeknights.tconstruct.smeltery.TinkerSmeltery;
import slimeknights.tconstruct.smeltery.block.component.SearedTankBlock.TankType;

import java.util.List;

/**
 * Recipe for a fuel for the melter or smeltery
 */
@SuppressWarnings("ClassCanBeRecord")  // API
@Getter
@ToString
public class MeltingFuel implements ICustomOutputRecipe<SingleFluidInput> {
  public static final RecordLoadable<MeltingFuel> LOADER = RecordLoadable.create(
    FluidStackSet.LOADABLE.defaultField("fluid", FluidStackSet.EMPTY, false, r -> r.input),
    IntLoadable.FROM_ONE.defaultField("duration", 0, MeltingFuel::getDuration),
    IntLoadable.FROM_ONE.requiredField("temperature", MeltingFuel::getTemperature),
    IntLoadable.FROM_ONE.requiredField("rate", MeltingFuel::getRate),
    MeltingFuel::new).validate((fuel, error) -> {
      // duration is optional (and ignored) for solid
      if (!FluidStackSet.EMPTY.equals(fuel.input) && fuel.duration == 0) {
        throw error.create("Missing JSON field duration");
      }
      return fuel;
    });

  private final FluidStackSet input;
  private final int duration;
  private final int temperature;
  private final int rate;

  public MeltingFuel(FluidStackSet input, int duration, int temperature, int rate) {
    this.input = input;
    this.duration = duration;
    this.temperature = temperature;
    this.rate = rate;
    // register this recipe with the lookup
    MeltingFuelLookup.addFuel(this);
  }

  /* Recipe methods */

  @Override
  public boolean matches(SingleFluidInput inv, Level worldIn) {
    return matches(inv.getFluid().getFluid());
  }

  /**
   * Checks if this fuel matches the given fluid
   * @param fluid  Fluid
   * @return  True if matches
   */
  public boolean matches(Fluid fluid) {
    return input.contains(fluid);
  }

  /**
   * Gets the amount of fluid consumed for the given fluid
   * @param inv  Inventory instance
   * @return  Amount of fluid consumed
   */
  public int getAmount(SingleFluidInput inv) {
    return getAmount(inv.getFluid());
  }

  /**
   * Gets the amount of fluid consumed for the given fluid
   * @param fluid  Fluid
   * @return  Amount of fluid consumed
   */
  public int getAmount(FluidStack fluid) {
    return input == null ? 0 : input.amount();
  }

  /**
   * Gets a list of all valid input fluids for this recipe
   * @return  Input fluids
   */
  public List<FluidStack> getInputs() {
    return input.display();
  }

  /* Recipe type methods */

  @Override
  public RecipeType<? extends Recipe<SingleFluidInput>> getType() {
    return TinkerRecipes.fuelType.get();
  }

  @Override
  public RecipeSerializer<? extends Recipe<SingleFluidInput>> getSerializer() {
    return TinkerRecipes.fuel.get();
  }

}
