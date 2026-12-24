package slimeknights.tconstruct.plugin.jei.util;

import com.jaymostinkering.client.jei.JeiFluids;
import com.jaymostinkering.neo.fluids.FluidStack;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import slimeknights.tconstruct.library.recipe.display.RecipeSlot;

import java.util.List;

/**
 * {@link RecipeSlotWrapper} for fluid slots, which cross between the port's fluids and JEI's.
 * @param slot     Slot to wrap
 * @param mirrors  Slots to update when the slot is updated
 */
public record FluidSlotWrapper(IRecipeSlotDrawable slot, List<IRecipeSlotDrawable> mirrors) implements RecipeSlot<FluidStack> {
  public FluidSlotWrapper(IRecipeSlotDrawable slot, IRecipeSlotDrawable... mirrors) {
    this(slot, List.of(mirrors));
  }

  @Override
  public FluidStack get() {
    return JeiFluids.displayed(slot);
  }

  @Override
  public void set(FluidStack fluid) {
    set(List.of(fluid));
  }

  @Override
  public void set(List<FluidStack> fluids) {
    slot.createDisplayOverrides().addIngredients(JeiFluids.TYPE, JeiFluids.of(fluids));
    for (IRecipeSlotDrawable mirror : mirrors) {
      mirror.createDisplayOverrides().addIngredients(JeiFluids.TYPE, JeiFluids.of(fluids));
    }
  }
}
