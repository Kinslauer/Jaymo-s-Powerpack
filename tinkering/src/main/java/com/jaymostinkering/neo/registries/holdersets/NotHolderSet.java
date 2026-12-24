package com.jaymostinkering.neo.registries.holdersets;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;

import java.util.List;

/** Everything in a registry that is not in the given set, as NeoForge's NotHolderSet ({@code neoforge:not}) */
public final class NotHolderSet<T> extends CompositeHolderSet<T> {
  private final HolderLookup.RegistryLookup<T> registryLookup;
  private final HolderSet<T> value;

  public NotHolderSet(HolderLookup.RegistryLookup<T> registryLookup, HolderSet<T> value) {
    this.registryLookup = registryLookup;
    this.value = value;
  }

  /** The set whose holders are left out */
  public HolderSet<T> value() {
    return value;
  }

  @Override
  protected List<Holder<T>> contents() {
    return registryLookup.listElements().filter(holder -> !value.contains(holder)).<Holder<T>>map(holder -> holder).toList();
  }

  @Override
  public boolean contains(Holder<T> holder) {
    return !value.contains(holder);
  }

  @Override
  public String toString() {
    return "NotSet(" + value + ")";
  }
}
