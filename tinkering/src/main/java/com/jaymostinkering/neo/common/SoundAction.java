package com.jaymostinkering.neo.common;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** A named moment a fluid makes a sound (filling a bucket, emptying it, vaporising), as NeoForge's SoundAction. */
public final class SoundAction {
  private static final Map<String, SoundAction> ACTIONS = new ConcurrentHashMap<>();
  private final String name;

  private SoundAction(String name) {
    this.name = name;
  }

  public static SoundAction get(String name) {
    return ACTIONS.computeIfAbsent(name, SoundAction::new);
  }

  public String name() {
    return name;
  }

  @Override
  public String toString() {
    return "SoundAction[" + name + "]";
  }
}
