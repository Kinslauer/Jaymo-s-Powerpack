package com.jaymostinkering.neo.common;

import com.jaymostinkering.neo.bus.IEventBus;

/** Holds the game event bus, as NeoForge's NeoForge class */
public final class NeoForge {
  private NeoForge() {}

  /** Game events, posted from Fabric callbacks and mixins */
  public static final IEventBus EVENT_BUS = new IEventBus("game");
}
