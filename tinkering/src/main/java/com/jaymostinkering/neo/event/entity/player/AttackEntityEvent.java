package com.jaymostinkering.neo.event.entity.player;

import com.jaymostinkering.neo.bus.ICancellableEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/** Posted when a player attacks an entity, before the attack, as NeoForge's AttackEntityEvent. Cancelling stops it. */
public class AttackEntityEvent extends PlayerEvent implements ICancellableEvent {
  private final Entity target;

  public AttackEntityEvent(Player player, Entity target) {
    super(player);
    this.target = target;
  }

  public Entity getTarget() {
    return target;
  }
}
