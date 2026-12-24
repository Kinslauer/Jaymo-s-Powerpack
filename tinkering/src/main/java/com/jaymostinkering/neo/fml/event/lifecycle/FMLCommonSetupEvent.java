package com.jaymostinkering.neo.fml.event.lifecycle;

import com.jaymostinkering.neo.bus.Event;

/** Posted once after registration, as NeoForge's FMLCommonSetupEvent; work queued here runs at once */
public final class FMLCommonSetupEvent extends Event {
  public void enqueueWork(Runnable work) {
    work.run();
  }
}
