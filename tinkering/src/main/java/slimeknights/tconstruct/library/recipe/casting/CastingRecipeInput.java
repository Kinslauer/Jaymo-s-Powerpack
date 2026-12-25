package slimeknights.tconstruct.library.recipe.casting;

import com.jaymostinkering.neo.fluids.FluidStack;
import slimeknights.mantle.recipe.input.SingleItemInput;

/**
 * Inventory containing a single item and a fluid
 */
public interface CastingRecipeInput extends SingleItemInput {
  /**
   * Gets the contained fluid in this inventory
   * @return  Contained fluid
   */
  FluidStack getFluid();

  /** Holds something while there is fluid: recipe lookup skips empty inputs, and most basin recipes use no cast */
  @Override
  default boolean isEmpty() {
    return getItem().isEmpty() && getFluid().isEmpty();
  }
}
