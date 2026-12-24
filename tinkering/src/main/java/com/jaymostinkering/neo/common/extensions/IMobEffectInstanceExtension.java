package com.jaymostinkering.neo.common.extensions;

import com.jaymostinkering.neo.common.EffectCure;

import java.util.Set;

/** Added to every MobEffectInstance (by a mixin): the cures that can end this instance, which callers may change */
public interface IMobEffectInstanceExtension {
  default Set<EffectCure> getCures() {
    throw new IllegalStateException("MobEffectInstance mixin not applied");
  }
}
