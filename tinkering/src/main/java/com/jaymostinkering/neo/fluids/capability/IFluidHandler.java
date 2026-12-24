package com.jaymostinkering.neo.fluids.capability;

import com.jaymostinkering.neo.fluids.FluidStack;

/** Something holding fluid in tanks, as NeoForge's IFluidHandler. Amounts are in millibuckets. */
public interface IFluidHandler {
  enum FluidAction {
    EXECUTE, SIMULATE;

    public boolean execute() {
      return this == EXECUTE;
    }

    public boolean simulate() {
      return this == SIMULATE;
    }
  }

  int getTanks();

  FluidStack getFluidInTank(int tank);

  int getTankCapacity(int tank);

  boolean isFluidValid(int tank, FluidStack stack);

  /** Fills from the resource, returning how much was (or would be) taken */
  int fill(FluidStack resource, FluidAction action);

  /** Drains up to the resource's amount of that fluid */
  FluidStack drain(FluidStack resource, FluidAction action);

  /** Drains up to the amount of whatever fluid comes first */
  FluidStack drain(int maxDrain, FluidAction action);
}
