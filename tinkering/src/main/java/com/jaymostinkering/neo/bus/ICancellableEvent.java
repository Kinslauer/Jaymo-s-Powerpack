package com.jaymostinkering.neo.bus;

/** An event a listener can cancel, as NeoForge's ICancellableEvent */
public interface ICancellableEvent {
  default void setCanceled(boolean canceled) {
    ((Event) this).canceled = canceled;
  }

  default boolean isCanceled() {
    return ((Event) this).canceled;
  }
}
