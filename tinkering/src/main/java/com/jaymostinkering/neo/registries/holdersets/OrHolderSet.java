package com.jaymostinkering.neo.registries.holdersets;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;

import java.util.List;

/** Everything in any of the given sets, as NeoForge's OrHolderSet ({@code neoforge:or}) */
public final class OrHolderSet<T> extends CompositeHolderSet<T> {
  private final List<HolderSet<T>> values;

  public OrHolderSet(List<HolderSet<T>> values) {
    this.values = List.copyOf(values);
  }

  /** The sets joined together */
  public List<HolderSet<T>> values() {
    return values;
  }

  @Override
  protected List<Holder<T>> contents() {
    return values.stream().flatMap(HolderSet::stream).distinct().toList();
  }

  @Override
  public boolean contains(Holder<T> holder) {
    for (HolderSet<T> set : values) {
      if (set.contains(holder)) {
        return true;
      }
    }
    return false;
  }

  @Override
  public String toString() {
    return "OrSet" + values;
  }
}
