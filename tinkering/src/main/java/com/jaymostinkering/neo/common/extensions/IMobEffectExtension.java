package com.jaymostinkering.neo.common.extensions;

import com.jaymostinkering.neo.common.EffectCure;
import com.jaymostinkering.neo.common.EffectCures;
import net.minecraft.world.effect.MobEffectInstance;

import java.util.Set;

/** Added to every MobEffect (by a mixin): the cures a new instance of the effect starts with, as NeoForge's */
public interface IMobEffectExtension {
  default void fillEffectCures(Set<EffectCure> cures, MobEffectInstance effectInstance) {
    cures.addAll(EffectCures.DEFAULT_CURES);
  }
}
