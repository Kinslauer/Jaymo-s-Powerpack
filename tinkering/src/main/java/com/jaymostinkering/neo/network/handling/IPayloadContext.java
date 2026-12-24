package com.jaymostinkering.neo.network.handling;

import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.player.Player;

import java.util.concurrent.CompletableFuture;

/** What a packet handler knows about its packet, as NeoForge's IPayloadContext */
public interface IPayloadContext {
  /** The player who sent it (on the server) or the local player (on the client) */
  Player player();

  /** Runs the task on the game thread */
  CompletableFuture<Void> enqueueWork(Runnable task);

  /** Which way the packet went */
  PacketFlow flow();

  /** Sends a packet back the way this one came */
  void reply(CustomPacketPayload payload);
}
