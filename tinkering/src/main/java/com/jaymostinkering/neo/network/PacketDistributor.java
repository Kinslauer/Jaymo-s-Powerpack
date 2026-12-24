package com.jaymostinkering.neo.network;

import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.function.Consumer;

/** Sends packets, as NeoForge's PacketDistributor, through Fabric's networking */
public final class PacketDistributor {
  private PacketDistributor() {}

  /** Set by the client initializer: sends a packet to the server */
  @Nullable
  public static Consumer<CustomPacketPayload> clientSender;

  public static void sendToServer(CustomPacketPayload payload, CustomPacketPayload... payloads) {
    if (clientSender == null) {
      throw new IllegalStateException("Cannot send to the server from a dedicated server");
    }
    clientSender.accept(payload);
    for (CustomPacketPayload other : payloads) {
      clientSender.accept(other);
    }
  }

  public static void sendToPlayer(ServerPlayer player, CustomPacketPayload payload, CustomPacketPayload... payloads) {
    if (ServerPlayNetworking.canSend(player, payload.type())) {
      ServerPlayNetworking.send(player, payload);
      for (CustomPacketPayload other : payloads) {
        ServerPlayNetworking.send(player, other);
      }
    }
  }

  private static void sendTo(Collection<ServerPlayer> players, CustomPacketPayload payload, CustomPacketPayload... payloads) {
    for (ServerPlayer player : players) {
      sendToPlayer(player, payload, payloads);
    }
  }

  public static void sendToPlayersInDimension(ServerLevel level, CustomPacketPayload payload, CustomPacketPayload... payloads) {
    sendTo(PlayerLookup.level(level), payload, payloads);
  }

  public static void sendToPlayersNear(ServerLevel level, @Nullable ServerPlayer excluded, double x, double y, double z, double radius, CustomPacketPayload payload, CustomPacketPayload... payloads) {
    for (ServerPlayer player : PlayerLookup.around(level, new Vec3(x, y, z), radius)) {
      if (player != excluded) {
        sendToPlayer(player, payload, payloads);
      }
    }
  }

  public static void sendToAllPlayers(MinecraftServer server, CustomPacketPayload payload, CustomPacketPayload... payloads) {
    sendTo(PlayerLookup.all(server), payload, payloads);
  }

  public static void sendToPlayersTrackingChunk(ServerLevel level, ChunkPos chunk, CustomPacketPayload payload, CustomPacketPayload... payloads) {
    sendTo(PlayerLookup.tracking(level, chunk), payload, payloads);
  }

  public static void sendToPlayersTrackingPosition(ServerLevel level, BlockPos pos, CustomPacketPayload payload, CustomPacketPayload... payloads) {
    sendTo(PlayerLookup.tracking(level, pos), payload, payloads);
  }

  public static void sendToPlayersTrackingEntity(Entity entity, CustomPacketPayload payload, CustomPacketPayload... payloads) {
    sendTo(PlayerLookup.tracking(entity), payload, payloads);
  }

  public static void sendToPlayersTrackingEntityAndSelf(Entity entity, CustomPacketPayload payload, CustomPacketPayload... payloads) {
    sendToPlayersTrackingEntity(entity, payload, payloads);
    if (entity instanceof ServerPlayer player) {
      sendToPlayer(player, payload, payloads);
    }
  }
}
