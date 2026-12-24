package com.jaymostinkering.neo.event.entity.player;

import com.jaymostinkering.neo.event.entity.living.LivingEvent;
import net.minecraft.world.entity.player.Player;

/** An event about a player, as NeoForge's PlayerEvent */
public abstract class PlayerEvent extends LivingEvent {
  private final Player player;

  protected PlayerEvent(Player player) {
    super(player);
    this.player = player;
  }

  @Override
  public Player getEntity() {
    return player;
  }

  /** Posted when a player respawns or returns from the End, with the old player, as NeoForge's PlayerEvent.Clone */
  public static class Clone extends PlayerEvent {
    private final Player original;
    private final boolean wasDeath;

    public Clone(Player newPlayer, Player oldPlayer, boolean wasDeath) {
      super(newPlayer);
      this.original = oldPlayer;
      this.wasDeath = wasDeath;
    }

    public Player getOriginal() {
      return original;
    }

    public boolean isWasDeath() {
      return wasDeath;
    }
  }
}
