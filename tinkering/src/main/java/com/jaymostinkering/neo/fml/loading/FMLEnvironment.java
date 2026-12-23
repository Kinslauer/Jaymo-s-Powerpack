package com.jaymostinkering.neo.fml.loading;

import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;

/** The running environment, as NeoForge's FMLEnvironment */
public final class FMLEnvironment {
  private FMLEnvironment() {}

  /** Whether this is a normal game rather than a development run */
  public static final boolean production = !FabricLoader.getInstance().isDevelopmentEnvironment();

  /** Whether this is the client */
  public static boolean isClient() {
    return FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT;
  }
}
