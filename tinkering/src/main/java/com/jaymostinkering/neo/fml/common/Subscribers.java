package com.jaymostinkering.neo.fml.common;

import com.jaymostinkering.neo.bus.IEventBus;
import com.jaymostinkering.neo.common.NeoForge;

/** Registers {@link EventBusSubscriber} classes */
public final class Subscribers {
  private Subscribers() {}

  /**
   * Adds the class's listeners to both buses. NeoForge picks the bus by event type, and each event here is only ever
   * posted to one bus, so a listener hears its event once either way.
   */
  public static void register(Class<?> holder) {
    IEventBus.MOD.register(holder);
    NeoForge.EVENT_BUS.register(holder);
  }
}
