package com.jaymostinkering.neo.common.extensions;

import com.jaymostinkering.neo.common.EffectCure;
import com.jaymostinkering.neo.common.EffectCures;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;

import java.util.Set;

/** Added to every MobEffect (by a mixin): the cures a new instance of the effect starts with, as NeoForge's, and a tick on clients */
public interface IMobEffectExtension {
  default void fillEffectCures(Set<EffectCure> cures, MobEffectInstance effectInstance) {
    cures.addAll(EffectCures.DEFAULT_CURES);
  }

  /**
   * Called each tick the effect applies on a client, where the game no longer runs {@code applyEffectTick}.
   * For effects that steer movement, which players work out on their own client.
   */
  default void applyClientEffectTick(LivingEntity living, int amplifier) {}
}
