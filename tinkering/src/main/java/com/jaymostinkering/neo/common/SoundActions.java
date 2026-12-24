package com.jaymostinkering.neo.common;

/** The sound moments a fluid has, as NeoForge's SoundActions. */
public final class SoundActions {
  private SoundActions() {}

  public static final SoundAction BUCKET_FILL = SoundAction.get("bucket_fill");
  public static final SoundAction BUCKET_EMPTY = SoundAction.get("bucket_empty");
  public static final SoundAction FLUID_VAPORIZE = SoundAction.get("fluid_vaporize");
}
