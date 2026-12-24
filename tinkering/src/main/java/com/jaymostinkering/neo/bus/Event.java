package com.jaymostinkering.neo.bus;

/** Base of every event posted on an {@link IEventBus}, as NeoForge's Event */
public abstract class Event {
  boolean canceled;
}
