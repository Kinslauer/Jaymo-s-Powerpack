package com.jaymostinkering.neo.fluids;

import com.jaymostinkering.neo.capabilities.Capabilities;
import com.jaymostinkering.neo.fluids.capability.IFluidHandler;
import com.jaymostinkering.neo.fluids.capability.IFluidHandlerItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/** Fluid handler lookups, as the parts of NeoForge's FluidUtil that Tinkers' Construct uses */
public final class FluidUtil {
  private FluidUtil() {}

  /** Gets the fluid handler of a stack; it may change the item, so read the result back from its container */
  public static Optional<IFluidHandlerItem> getFluidHandler(ItemStack stack) {
    return Optional.ofNullable(Capabilities.FluidHandler.ITEM.getCapability(stack));
  }

  /** Gets the fluid a stack holds, if any */
  public static Optional<FluidStack> getFluidContained(ItemStack container) {
    if (!container.isEmpty()) {
      Optional<FluidStack> contained = getFluidHandler(container.copyWithCount(1)).map(handler -> handler.drain(Integer.MAX_VALUE, IFluidHandler.FluidAction.SIMULATE));
      if (contained.isPresent() && !contained.get().isEmpty()) {
        return contained;
      }
    }
    return Optional.empty();
  }

  /** Gets the fluid handler at a place */
  public static Optional<IFluidHandler> getFluidHandler(Level level, BlockPos pos, @Nullable Direction side) {
    return Optional.ofNullable(Capabilities.FluidHandler.BLOCK.getCapability(level, pos, side));
  }
}
