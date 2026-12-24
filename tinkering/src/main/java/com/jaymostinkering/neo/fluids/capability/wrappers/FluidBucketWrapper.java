package com.jaymostinkering.neo.fluids.capability.wrappers;

import com.jaymostinkering.neo.fluids.FluidStack;
import com.jaymostinkering.neo.fluids.FluidType;
import com.jaymostinkering.neo.fluids.capability.IFluidHandlerItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

/**
 * Fluid handler for a bucket item, as NeoForge's FluidBucketWrapper: holds one bucket of the bucket's fluid, and turns
 * into an empty bucket when drained or a filled bucket when filled.
 */
public class FluidBucketWrapper implements IFluidHandlerItem {
  protected ItemStack container;

  public FluidBucketWrapper(ItemStack container) {
    this.container = container;
  }

  @Override
  public ItemStack getContainer() {
    return container;
  }

  /** Whether this bucket can be filled with the given fluid */
  public boolean canFillFluidType(FluidStack fluid) {
    return !fluid.isEmpty() && fluid.getFluid().getBucket() != Items.AIR && fluid.getComponentsPatch().isEmpty();
  }

  /** Fluid held by the bucket */
  public FluidStack getFluid() {
    Item item = container.getItem();
    if (item instanceof BucketItem bucket) {
      Fluid fluid = bucket.content;
      if (fluid != Fluids.EMPTY) {
        return new FluidStack(fluid, FluidType.BUCKET_VOLUME);
      }
    }
    return FluidStack.EMPTY;
  }

  /** Changes the container to hold the given fluid, or an empty bucket */
  protected void setFluid(FluidStack fluid) {
    if (fluid.isEmpty()) {
      container = new ItemStack(Items.BUCKET);
    } else {
      container = new ItemStack(fluid.getFluid().getBucket());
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
    return FluidType.BUCKET_VOLUME;
  }

  @Override
  public boolean isFluidValid(int tank, FluidStack stack) {
    return true;
  }

  @Override
  public int fill(FluidStack resource, FluidAction action) {
    if (container.getCount() != 1 || resource.getAmount() < FluidType.BUCKET_VOLUME || !getFluid().isEmpty() || !canFillFluidType(resource)) {
      return 0;
    }
    if (action.execute()) {
      setFluid(resource);
    }
    return FluidType.BUCKET_VOLUME;
  }

  @Override
  public FluidStack drain(FluidStack resource, FluidAction action) {
    if (container.getCount() != 1 || resource.getAmount() < FluidType.BUCKET_VOLUME) {
      return FluidStack.EMPTY;
    }
    FluidStack fluid = getFluid();
    if (!fluid.isEmpty() && FluidStack.isSameFluidSameComponents(fluid, resource)) {
      if (action.execute()) {
        setFluid(FluidStack.EMPTY);
      }
      return fluid;
    }
    return FluidStack.EMPTY;
  }

  @Override
  public FluidStack drain(int maxDrain, FluidAction action) {
    if (container.getCount() != 1 || maxDrain < FluidType.BUCKET_VOLUME) {
      return FluidStack.EMPTY;
    }
    FluidStack fluid = getFluid();
    if (!fluid.isEmpty()) {
      if (action.execute()) {
        setFluid(FluidStack.EMPTY);
      }
      return fluid;
    }
    return FluidStack.EMPTY;
  }
}
