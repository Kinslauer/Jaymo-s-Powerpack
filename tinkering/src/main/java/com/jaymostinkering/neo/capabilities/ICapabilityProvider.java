package com.jaymostinkering.neo.capabilities;

import org.jetbrains.annotations.Nullable;

/** Gives a capability for an object, as NeoForge's ICapabilityProvider */
@FunctionalInterface
public interface ICapabilityProvider<O, C, T> {
  @Nullable
  T getCapability(O object, @Nullable C context);
}
