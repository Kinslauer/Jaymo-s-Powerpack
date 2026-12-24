package com.jaymostinkering.neo.common.util;

/** Stands in for NeoForge's TriState: yes, no, or let the default decide */
public enum TriState {
  TRUE,
  DEFAULT,
  FALSE;

  public boolean isTrue() {
    return this == TRUE;
  }

  public boolean isDefault() {
    return this == DEFAULT;
  }

  public boolean isFalse() {
    return this == FALSE;
  }
}
