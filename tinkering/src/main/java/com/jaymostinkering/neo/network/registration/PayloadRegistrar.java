package com.jaymostinkering.neo.network.registration;

import com.jaymostinkering.neo.network.handling.IPayloadContext;
import com.jaymostinkering.neo.network.handling.IPayloadHandler;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.player.Player;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.concurrent.CompletableFuture;

/**
 * Registers packets with Fabric's networking, as NeoForge's PayloadRegistrar. Packets to the server get their receiver
 * here; packets to the client are kept for the client initializer, which hooks them up through {@link #hookUpClient}.
 */
public final class PayloadRegistrar {
  /** A packet the client should handle */
  public record ClientHandler<T extends CustomPacketPayload>(CustomPacketPayload.Type<T> type, IPayloadHandler<T> handler) {}

  /** Client packet handlers waiting for the client initializer */
  private static final List<ClientHandler<?>> CLIENT_HANDLERS = new ArrayList<>();
  /** Hooks a handler up to the client's networking, set by the client initializer */
  @Nullable
  private static Consumer<ClientHandler<?>> clientSink;

  /** Called by the client initializer: hands over every client packet handler registered so far, and each one after */
  public static synchronized void hookUpClient(Consumer<ClientHandler<?>> sink) {
    clientSink = sink;
    CLIENT_HANDLERS.forEach(sink);
    CLIENT_HANDLERS.clear();
  }

  private static synchronized void addClientHandler(ClientHandler<?> handler) {
    if (clientSink != null) {
      clientSink.accept(handler);
    } else {
      CLIENT_HANDLERS.add(handler);
    }
  }

  private final String version;

  public PayloadRegistrar(String version) {
    this.version = version;
  }

  /** The protocol version these packets were registered under */
  public String version() {
    return version;
  }

  public PayloadRegistrar versioned(String version) {
    return new PayloadRegistrar(version);
  }

  public PayloadRegistrar optional() {
    return this;
  }

  public <T extends CustomPacketPayload> PayloadRegistrar playToServer(CustomPacketPayload.Type<T> type, StreamCodec<? super RegistryFriendlyByteBuf, T> codec, IPayloadHandler<T> handler) {
    PayloadTypeRegistry.serverboundPlay().register(type, codec);
    ServerPlayNetworking.registerGlobalReceiver(type, (payload, context) -> handler.handle(payload, new ServerContext(context)));
    return this;
  }

  public <T extends CustomPacketPayload> PayloadRegistrar playToClient(CustomPacketPayload.Type<T> type, StreamCodec<? super RegistryFriendlyByteBuf, T> codec, IPayloadHandler<T> handler) {
    PayloadTypeRegistry.clientboundPlay().register(type, codec);
    addClientHandler(new ClientHandler<>(type, handler));
    return this;
  }

  public <T extends CustomPacketPayload> PayloadRegistrar playToClient(CustomPacketPayload.Type<T> type, StreamCodec<? super RegistryFriendlyByteBuf, T> codec) {
    PayloadTypeRegistry.clientboundPlay().register(type, codec);
    return this;
  }

  public <T extends CustomPacketPayload> PayloadRegistrar playBidirectional(CustomPacketPayload.Type<T> type, StreamCodec<? super RegistryFriendlyByteBuf, T> codec, IPayloadHandler<T> handler) {
    playToServer(type, codec, handler);
    return playToClient(type, codec, handler);
  }

  private record ServerContext(ServerPlayNetworking.Context context) implements IPayloadContext {
    @Override
    public Player player() {
      return context.player();
    }

    @Override
    public CompletableFuture<Void> enqueueWork(Runnable task) {
      return context.server().submit(task);
    }

    @Override
    public PacketFlow flow() {
      return PacketFlow.SERVERBOUND;
    }

    @Override
    public void reply(CustomPacketPayload payload) {
      context.responseSender().sendPacket(payload);
    }
  }
}
