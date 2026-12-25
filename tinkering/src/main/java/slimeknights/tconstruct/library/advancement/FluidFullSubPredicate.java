package slimeknights.tconstruct.library.advancement;

import com.mojang.serialization.Codec;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.predicates.DataComponentPredicate;
import net.minecraft.core.HolderSet;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import com.jaymostinkering.neo.capabilities.Capabilities;
import com.jaymostinkering.neo.fluids.FluidStack;
import com.jaymostinkering.neo.fluids.capability.IFluidHandlerItem;
import slimeknights.mantle.data.codec.MantleCodecs;
import slimeknights.mantle.recipe.ingredient.IngredientHelper;

import java.util.List;

/** Checks that the given item is full of the given fluid in its fluid tank */
public record FluidFullSubPredicate(HolderSet<Fluid> fluid) implements DataComponentPredicate {
  public static final Codec<FluidFullSubPredicate> CODEC = MantleCodecs.FLUID_SET.xmap(FluidFullSubPredicate::new, FluidFullSubPredicate::fluid);

  public FluidFullSubPredicate(Fluid... fluids) {
    this(IngredientHelper.fluidSet(List.of(fluids)));
  }

  @Override
  public boolean matches(DataComponentGetter components) {
    // only item stacks can hold a tool or a tank
    if (!(components instanceof ItemStack stack)) {
      return false;
    }
    IFluidHandlerItem fluidHandler = stack.getCapability(Capabilities.FluidHandler.ITEM);
    if (fluidHandler != null && fluidHandler.getTanks() > 0) {
      FluidStack fluid = fluidHandler.getFluidInTank(0);
      return !fluid.isEmpty() && fluid.getAmount() == fluidHandler.getTankCapacity(0) && fluid.is(this.fluid);
    }
    return false;
  }
}
