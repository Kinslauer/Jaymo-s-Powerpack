package com.jaymostinkering.neo.capabilities;

import com.jaymostinkering.neo.fluids.capability.IFluidHandler;
import com.jaymostinkering.neo.fluids.capability.IFluidHandlerItem;
import com.jaymostinkering.neo.items.IItemHandler;
import net.minecraft.core.Direction;

/** The capabilities Mantle and Tinkers' Construct use, as NeoForge's Capabilities */
public final class Capabilities {
  private Capabilities() {}

  public static final class FluidHandler {
    private FluidHandler() {}

    public static final BlockCapability<IFluidHandler, Direction> BLOCK = new BlockCapability<>("fluid_handler");
    public static final ItemCapability<IFluidHandlerItem, Void> ITEM = new ItemCapability<>("fluid_handler_item");
  }

  public static final class EnergyStorage {
    private EnergyStorage() {}

    public static final ItemCapability<com.jaymostinkering.neo.energy.IEnergyStorage, Void> ITEM = new ItemCapability<>("energy_item");
  }

  public static final class ItemHandler {
    private ItemHandler() {}

    public static final BlockCapability<IItemHandler, Direction> BLOCK = new BlockCapability<>("item_handler");
    public static final ItemCapability<IItemHandler, Void> ITEM = new ItemCapability<>("item_handler_item");
  }
}
