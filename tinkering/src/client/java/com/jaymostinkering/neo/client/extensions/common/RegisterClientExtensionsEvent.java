package com.jaymostinkering.neo.client.extensions.common;

import com.jaymostinkering.neo.bus.Event;
import com.jaymostinkering.neo.fluids.FluidType;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Registers client extensions, as NeoForge's RegisterClientExtensionsEvent; only fluid types are used here. Posted once
 * at client start-up. Also holds the registered extensions for {@link IClientFluidTypeExtensions#of}.
 */
public class RegisterClientExtensionsEvent extends Event {
  private static final Map<FluidType, IClientFluidTypeExtensions> FLUID_TYPES = new ConcurrentHashMap<>();
  private static final Map<Fluid, IClientFluidTypeExtensions> FROM_MODEL = new ConcurrentHashMap<>();

  /** Registers the extension for the given fluid types */
  public void registerFluidType(IClientFluidTypeExtensions extension, FluidType... types) {
    for (FluidType type : types) {
      if (FLUID_TYPES.putIfAbsent(type, extension) != null) {
        throw new IllegalStateException("Fluid type " + type.getDescriptionId() + " already has client extensions");
      }
    }
  }

  /** Gives a fluid type an extension if it was left without one */
  public static void registerIfMissing(FluidType type, Function<FluidType, IClientFluidTypeExtensions> extension) {
    FLUID_TYPES.computeIfAbsent(type, extension);
  }

  /** Checks if the given fluid type already has an extension */
  public boolean isFluidTypeRegistered(FluidType type) {
    return FLUID_TYPES.containsKey(type);
  }

  /** Gets the extension registered for a type, if any */
  @Nullable
  static IClientFluidTypeExtensions registered(FluidType type) {
    return FLUID_TYPES.get(type);
  }

  static IClientFluidTypeExtensions get(FluidType type) {
    return FLUID_TYPES.getOrDefault(type, IClientFluidTypeExtensions.DEFAULT);
  }

  static IClientFluidTypeExtensions get(Fluid fluid) {
    if (fluid == Fluids.EMPTY) {
      return IClientFluidTypeExtensions.DEFAULT;
    }
    IClientFluidTypeExtensions extension = FLUID_TYPES.get(FluidType.of(fluid));
    if (extension != null) {
      return extension;
    }
    return FROM_MODEL.computeIfAbsent(fluid, ModelFluidExtensions::new);
  }
}
