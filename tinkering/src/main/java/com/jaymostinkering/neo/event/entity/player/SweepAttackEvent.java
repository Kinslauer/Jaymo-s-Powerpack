package com.jaymostinkering.neo.event.entity.player;

import com.jaymostinkering.neo.bus.ICancellableEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/** Decides whether a player's attack sweeps, as NeoForge's SweepAttackEvent */
public class SweepAttackEvent extends PlayerEvent implements ICancellableEvent {
  private final Entity target;
  private final boolean isVanillaSweep;
  private boolean isSweeping;

  public SweepAttackEvent(Player player, Entity target, boolean isVanillaSweep) {
    super(player);
    this.target = target;
    this.isSweeping = this.isVanillaSweep = isVanillaSweep;
  }

  public Entity getTarget() {
    return target;
  }

  public boolean isVanillaSweep() {
    return isVanillaSweep;
  }

  public boolean isSweeping() {
    return isSweeping;
  }

  public void setSweeping(boolean sweep) {
    this.isSweeping = sweep;
  }
}
