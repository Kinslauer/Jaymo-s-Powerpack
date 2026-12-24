package com.jaymostinkering.neo.fml;

/** Loading state, as NeoForge's ModLoader. Fabric stops on a loading error, so there are never errors to skip work for. */
public final class ModLoader {
  private ModLoader() {}

  public static boolean hasErrors() {
    return false;
  }
}
