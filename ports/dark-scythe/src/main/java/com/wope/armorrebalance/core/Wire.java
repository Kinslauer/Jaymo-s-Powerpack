package com.wope.armorrebalance.core;

import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.fabricmc.api.EnvType;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.codec.StreamDecoder;
import net.minecraft.network.codec.StreamMemberEncoder;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** What the two sides tell each other. */
public final class Wire {
   public static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String id) {
      return new CustomPacketPayload.Type<>(Core.rl(id));
   }

   public <T extends CustomPacketPayload> void toServer(
      CustomPacketPayload.Type<T> id, StreamMemberEncoder<RegistryFriendlyByteBuf, T> write, StreamDecoder<RegistryFriendlyByteBuf, T> read, BiConsumer<T, ServerPlayer> action
   ) {
      PayloadTypeRegistry.serverboundPlay().register(id, StreamCodec.ofMember(write, read));
      ServerPlayNetworking.registerGlobalReceiver(id, (m, c) -> action.accept(m, c.player()));
   }

   public <T extends CustomPacketPayload> void toClient(
      CustomPacketPayload.Type<T> id, StreamMemberEncoder<RegistryFriendlyByteBuf, T> write, StreamDecoder<RegistryFriendlyByteBuf, T> read, Consumer<T> action
   ) {
      PayloadTypeRegistry.clientboundPlay().register(id, StreamCodec.ofMember(write, read));
      if (FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT) {
         There.hears(id, action);
      }
   }

   public static void server(CustomPacketPayload m) {
      There.says(m);
   }

   public static void send(ServerPlayer to, CustomPacketPayload m) {
      if (to.connection != null && ServerPlayNetworking.canSend(to, m.type())) {
         ServerPlayNetworking.send(to, m);
      }
   }

   public static void tracking(Entity who, boolean self, CustomPacketPayload m) {
      for (ServerPlayer p : PlayerLookup.tracking(who)) {
         if (p != who) {
            send(p, m);
         }
      }
      if (self && who instanceof ServerPlayer p) {
         send(p, m);
      }
   }

   public static void near(ServerLevel level, Vec3 at, double range, CustomPacketPayload m) {
      for (ServerPlayer p : PlayerLookup.around(level, at, range)) {
         send(p, m);
      }
   }

   /** Only the client has these classes. */
   private static final class There {
      static <T extends CustomPacketPayload> void hears(CustomPacketPayload.Type<T> id, Consumer<T> action) {
         ClientPlayNetworking.registerGlobalReceiver(id, (m, c) -> action.accept(m));
      }

      static void says(CustomPacketPayload m) {
         if (ClientPlayNetworking.canSend(m.type())) {
            ClientPlayNetworking.send(m);
         }
      }
   }
}
