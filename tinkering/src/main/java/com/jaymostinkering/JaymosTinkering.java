package com.jaymostinkering;

import com.jaymostinkering.neo.NeoShim;
import net.fabricmc.api.ModInitializer;
import slimeknights.mantle.Mantle;

/** Starts Jaymo's Tinkering: the NeoForge stand-ins first, then Mantle, then registration and the start-up events. */
public final class JaymosTinkering implements ModInitializer {
  public static final String MOD_ID = "jaymostinkering";

  @Override
  public void onInitialize() {
    NeoShim.init();
    new Mantle(NeoShim.modBus());
    NeoShim.finishInit();
  }
}
