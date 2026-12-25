package com.jaymostinkering.neo.fml.config;

import com.jaymostinkering.neo.common.ModConfigSpec;
import net.fabricmc.loader.api.FabricLoader;

/** Config sides, as NeoForge's ModConfig, and loading a spec into its file */
public final class ModConfig {
  private ModConfig() {}

  public enum Type { CLIENT, COMMON, SERVER, STARTUP }

  /**
   * Loads the spec from {@code config/jaymostinkering/<name>-<type>.toml}. Server options are kept in the config folder
   * too rather than per world, since this pack runs one world per server.
   */
  public static void register(String name, Type type, ModConfigSpec spec) {
    spec.load(FabricLoader.getInstance().getConfigDir().resolve("jaymostinkering").resolve(ModConfigSpec.fileName(name, type.name())));
  }
}
