package slimeknights.tconstruct.library.recipe.melting;

import com.jaymostinkering.neo.fluids.FluidStack;
import slimeknights.mantle.recipe.input.SingleItemInput;

/** Interface for melting inventories */
public interface MeltingRecipeInput extends SingleItemInput {
  /**
   * Gets the logic to boost an ore with the ore rate
   * @return  Nuggets per ore
   */
  OreRate getOreRate();

  /** Ore rate logic in a melting container */
  interface OreRate {
    /** Boosts the given integer by the rate */
    int applyOreBoost(OreRateType rate, int amount);

    /** Boosts the given fluid stack by the rate */
    default FluidStack applyOreBoost(OreRateType rate, FluidStack fluid, boolean forceCopy) {
      if (rate == OreRateType.DEFAULT || rate == OreRateType.NONE) {
        return forceCopy ? fluid.copy() : fluid;
      }
      return fluid.copyWithAmount(applyOreBoost(rate, fluid.getAmount()));
    }
  }

  /** Ore rate options */
  enum OreRateType {
    /** No boost */
    NONE,
    /** Metal boost, works with divisions of 9 */
    METAL,
    /** Gem boost, works with divisions of 4 */
    GEM,
    /** Default value, used in place of null to indicate the value should be fetched from another source. If o default exits acts as NONE. */
    DEFAULT;

    /** Returns the passed argument if this is default, else return self */
    public OreRateType orElse(OreRateType type) {
      if (this == DEFAULT) {
        return type;
      }
      return this;
    }
  }
}
