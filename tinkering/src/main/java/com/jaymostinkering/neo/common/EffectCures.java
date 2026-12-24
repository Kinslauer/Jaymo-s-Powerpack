package com.jaymostinkering.neo.common;

import java.util.Set;

/** The cures vanilla effects have, as NeoForge's EffectCures. Drinking milk and a totem saving a life both use {@link #MILK}. */
public final class EffectCures {
  private EffectCures() {}

  public static final EffectCure MILK = EffectCure.get("milk");
  public static final EffectCure HONEY = EffectCure.get("honey");
  public static final EffectCure PROTECTED_BY_TOTEM = EffectCure.get("protected_by_totem");
  public static final Set<EffectCure> DEFAULT_CURES = Set.of(MILK, PROTECTED_BY_TOTEM);
}
