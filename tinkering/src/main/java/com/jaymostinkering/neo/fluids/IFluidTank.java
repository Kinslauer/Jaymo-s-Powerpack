package com.jaymostinkering.neo.fluids;

import com.jaymostinkering.neo.fluids.capability.IFluidHandler.FluidAction;

/** A single tank of fluid, as NeoForge's IFluidTank */
public interface IFluidTank {
  FluidStack getFluid();

  int getFluidAmount();

  int getCapacity();

  boolean isFluidValid(FluidStack stack);

  int fill(FluidStack resource, FluidAction action);

  FluidStack drain(int maxDrain, FluidAction action);

  FluidStack drain(FluidStack resource, FluidAction action);
}
