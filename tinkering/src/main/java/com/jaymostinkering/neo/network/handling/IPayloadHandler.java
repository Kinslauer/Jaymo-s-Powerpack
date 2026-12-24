package com.jaymostinkering.neo.network.handling;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Handles a received packet, as NeoForge's IPayloadHandler */
@FunctionalInterface
public interface IPayloadHandler<T extends CustomPacketPayload> {
  void handle(T payload, IPayloadContext context);
}
