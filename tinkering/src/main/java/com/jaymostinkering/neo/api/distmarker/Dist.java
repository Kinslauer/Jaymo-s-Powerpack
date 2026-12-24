package com.jaymostinkering.neo.api.distmarker;

/** Which side, as NeoForge's Dist */
public enum Dist {
  CLIENT, DEDICATED_SERVER;

  public boolean isClient() {
    return this == CLIENT;
  }

  public boolean isDedicatedServer() {
    return this == DEDICATED_SERVER;
  }
}
