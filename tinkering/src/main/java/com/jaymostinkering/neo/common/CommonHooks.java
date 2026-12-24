package com.jaymostinkering.neo.common;

import com.jaymostinkering.neo.event.entity.player.CriticalHitEvent;
import com.jaymostinkering.neo.event.entity.player.SweepAttackEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/** The few NeoForge CommonHooks Mantle calls: they post the event on {@link NeoForge#EVENT_BUS} and hand it back */
public final class CommonHooks {
  private CommonHooks() {}

  public static CriticalHitEvent fireCriticalHit(Player player, Entity target, boolean vanillaCritical, float damageModifier) {
    return NeoForge.EVENT_BUS.post(new CriticalHitEvent(player, target, damageModifier, vanillaCritical));
  }

  public static SweepAttackEvent fireSweepAttack(Player player, Entity target, boolean isVanillaSweep) {
    return NeoForge.EVENT_BUS.post(new SweepAttackEvent(player, target, isVanillaSweep));
  }
}
