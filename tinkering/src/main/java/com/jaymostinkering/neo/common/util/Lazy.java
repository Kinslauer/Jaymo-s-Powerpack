package com.jaymostinkering.neo.common.util;

import javax.annotation.Nullable;
import java.util.function.Supplier;

/** Stands in for NeoForge's Lazy: a supplier that computes its value once, on first use, until invalidated */
public final class Lazy<T> implements Supplier<T> {
  @Nullable
  private Supplier<T> supplier;
  private final Supplier<T> original;
  @Nullable
  private T value;

  private Lazy(Supplier<T> supplier) {
    this.supplier = supplier;
    this.original = supplier;
  }

  public static <T> Lazy<T> of(Supplier<T> supplier) {
    return new Lazy<>(supplier);
  }

  /** Forgets the value so the next get computes it again */
  public synchronized void invalidate() {
    this.value = null;
    this.supplier = original;
  }

  @Override
  public synchronized T get() {
    if (supplier != null) {
      value = supplier.get();
      supplier = null;
    }
    return value;
  }
}
