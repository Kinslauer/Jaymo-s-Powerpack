package com.jaymostinkering.neo.fluids.capability.templates;

import com.jaymostinkering.neo.fluids.FluidStack;
import com.jaymostinkering.neo.fluids.IFluidTank;
import com.jaymostinkering.neo.fluids.capability.IFluidHandler;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.function.Predicate;

/** A tank of one fluid with a capacity and an optional check on what may go in, as NeoForge's FluidTank */
public class FluidTank implements IFluidHandler, IFluidTank {
  protected Predicate<FluidStack> validator;
  protected FluidStack fluid = FluidStack.EMPTY;
  protected int capacity;

  public FluidTank(int capacity) {
    this(capacity, stack -> true);
  }

  public FluidTank(int capacity, Predicate<FluidStack> validator) {
    this.capacity = capacity;
    this.validator = validator;
  }

  public FluidTank setCapacity(int capacity) {
    this.capacity = capacity;
    return this;
  }

  public FluidTank setValidator(Predicate<FluidStack> validator) {
    if (validator != null) {
      this.validator = validator;
    }
    return this;
  }

  @Override
  public boolean isFluidValid(FluidStack stack) {
    return validator.test(stack);
  }

  @Override
  public int getCapacity() {
    return capacity;
  }

  @Override
  public FluidStack getFluid() {
    return fluid;
  }

  @Override
  public int getFluidAmount() {
    return fluid.getAmount();
  }

  /** Reads the fluid from a tag holding it under "Fluid" */
  public FluidTank readFromNBT(HolderLookup.Provider registries, CompoundTag nbt) {
    fluid = nbt.getCompound("Fluid")
      .flatMap(tag -> FluidStack.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag).result())
      .orElse(FluidStack.EMPTY);
    return this;
  }

  /** Writes the fluid into the tag under "Fluid" */
  public CompoundTag writeToNBT(HolderLookup.Provider registries, CompoundTag nbt) {
    if (!fluid.isEmpty()) {
      FluidStack.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), fluid).result().ifPresent(tag -> nbt.put("Fluid", tag));
    }
    return nbt;
  }

  /** Reads the fluid from a block entity's or entity's saved data */
  public FluidTank read(ValueInput input) {
    fluid = input.read("Fluid", FluidStack.CODEC).orElse(FluidStack.EMPTY);
    return this;
  }

  /** Writes the fluid into a block entity's or entity's saved data */
  public void write(ValueOutput output) {
    if (!fluid.isEmpty()) {
      output.store("Fluid", FluidStack.CODEC, fluid);
    }
  }

  @Override
  public int getTanks() {
    return 1;
  }

  @Override
  public FluidStack getFluidInTank(int tank) {
    return getFluid();
  }

  @Override
  public int getTankCapacity(int tank) {
    return getCapacity();
  }

  @Override
  public boolean isFluidValid(int tank, FluidStack stack) {
    return isFluidValid(stack);
  }

  @Override
  public int fill(FluidStack resource, FluidAction action) {
    if (resource.isEmpty() || !isFluidValid(resource)) {
      return 0;
    }
    if (fluid.isEmpty()) {
      int amount = Math.min(capacity, resource.getAmount());
      if (action.execute() && amount > 0) {
        fluid = resource.copyWithAmount(amount);
        onContentsChanged();
      }
      return amount;
    }
    if (!FluidStack.isSameFluidSameComponents(fluid, resource)) {
      return 0;
    }
    int filled = Math.min(capacity - fluid.getAmount(), resource.getAmount());
    if (action.execute() && filled > 0) {
      fluid.grow(filled);
      onContentsChanged();
    }
    return filled;
  }

  @Override
  public FluidStack drain(FluidStack resource, FluidAction action) {
    if (resource.isEmpty() || !FluidStack.isSameFluidSameComponents(resource, fluid)) {
      return FluidStack.EMPTY;
    }
    return drain(resource.getAmount(), action);
  }

  @Override
  public FluidStack drain(int maxDrain, FluidAction action) {
    int drained = Math.min(maxDrain, fluid.getAmount());
    FluidStack stack = fluid.copyWithAmount(drained);
    if (action.execute() && drained > 0) {
      fluid.shrink(drained);
      onContentsChanged();
    }
    return stack;
  }

  /** Called whenever the contents change */
  protected void onContentsChanged() {}

  public void setFluid(FluidStack stack) {
    this.fluid = stack;
  }

  public boolean isEmpty() {
    return fluid.isEmpty();
  }

  public int getSpace() {
    return Math.max(0, capacity - fluid.getAmount());
  }
}
