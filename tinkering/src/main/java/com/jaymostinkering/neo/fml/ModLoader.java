package com.jaymostinkering.neo.fml;

import com.jaymostinkering.neo.NeoShim;
import com.jaymostinkering.neo.bus.Event;

import java.util.function.Function;

/** Loading state, as NeoForge's ModLoader. Fabric stops on a loading error, so there are never errors to skip work for. */
public final class ModLoader {
  private ModLoader() {}

  public static boolean hasErrors() {
    return false;
  }

  /**
   * Makes an event for each mod and posts it on that mod's bus. Only this mod has a NeoForge style bus here,
   * so the event is made once, for this mod, and posted on its bus.
   */
  public static <T extends Event> void runEventGenerator(Function<ModContainer, T> generator) {
    NeoShim.modBus().post(generator.apply(ModContainer.self()));
  }
}
