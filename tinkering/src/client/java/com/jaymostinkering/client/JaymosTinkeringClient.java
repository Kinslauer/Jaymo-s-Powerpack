package com.jaymostinkering.client;

import com.jaymostinkering.neo.common.extensions.FreshBlockEntities;
import com.jaymostinkering.neo.common.extensions.IBlockEntityExtension;
import com.jaymostinkering.neo.network.PacketDistributor;
import com.jaymostinkering.neo.network.handling.IPayloadContext;
import com.jaymostinkering.neo.network.registration.PayloadRegistrar;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientBlockEntityEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.player.Player;
import slimeknights.mantle.client.ClientEvents;
import slimeknights.mantle.client.ClientLookups;
import slimeknights.mantle.client.SafeClientAccess;
import slimeknights.tconstruct.common.client.TinkerClientHooksImpl;
import slimeknights.tconstruct.shared.TinkerClient;

import java.util.concurrent.CompletableFuture;

/** Client start-up of Jaymo's Tinkering: Mantle's client side and then Tinkers', after the common start-up has registered everything */
public final class JaymosTinkeringClient implements ClientModInitializer {
  @Override
  public void onInitializeClient() {
    // lets common code ask for the client's level, player and tooltip keys
    SafeClientAccess.client = new ClientLookups();
    // packets to the client were registered by the common start-up, which cannot name the client's networking
    PayloadRegistrar.hookUpClient(JaymosTinkeringClient::receive);
    PacketDistributor.clientSender = ClientPlayNetworking::send;
    ClientBlockEntityEvents.BLOCK_ENTITY_LOAD.register((blockEntity, level) -> {
      if (blockEntity instanceof IBlockEntityExtension) {
        ((FreshBlockEntities)level).jaymostinkering$addFresh(blockEntity);
      }
    });
    ClientEvents.init();
    TinkerClientHooksImpl.init();
    TinkerClient.init();
  }

  private static <T extends CustomPacketPayload> void receive(PayloadRegistrar.ClientHandler<T> handler) {
    ClientPlayNetworking.registerGlobalReceiver(handler.type(), (payload, context) -> handler.handler().handle(payload, new ClientContext(context)));
  }

  /** What a handler knows about a packet from the server */
  private record ClientContext(ClientPlayNetworking.Context context) implements IPayloadContext {
    @Override
    public Player player() {
      return context.player();
    }

    @Override
    public CompletableFuture<Void> enqueueWork(Runnable task) {
      return context.client().submit(task);
    }

    @Override
    public PacketFlow flow() {
      return PacketFlow.CLIENTBOUND;
    }

    @Override
    public void reply(CustomPacketPayload payload) {
      context.responseSender().sendPacket(payload);
    }
  }
}
