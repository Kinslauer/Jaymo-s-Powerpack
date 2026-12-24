package com.jaymostinkering.neo.event;

import com.jaymostinkering.neo.bus.Event;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.jetbrains.annotations.Nullable;

/**
 * Posted when a player should get the server's data (on joining and after /reload), as NeoForge's OnDatapackSyncEvent.
 * Fabric reports this one player at a time, so {@link #getPlayer()} is always set.
 */
public class OnDatapackSyncEvent extends Event {
  private final PlayerList playerList;
  @Nullable
  private final ServerPlayer player;

  public OnDatapackSyncEvent(PlayerList playerList, @Nullable ServerPlayer player) {
    this.playerList = playerList;
    this.player = player;
  }

  public PlayerList getPlayerList() {
    return playerList;
  }

  @Nullable
  public ServerPlayer getPlayer() {
    return player;
  }
}
