package com.jaymoskitchen.client.snow;

import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public final class ClientPlatform {
    private ClientPlatform() {
    }

    public static void send(CustomPacketPayload payload) {
        ClientPlayNetworking.send((CustomPacketPayload)payload);
    }

    public static <T extends CustomPacketPayload> void receive(CustomPacketPayload.Type<T> type, Consumer<T> handler) {
        ClientPlayNetworking.registerGlobalReceiver(type, (payload, context) -> handler.accept(payload));
    }

    public static void onStartTick(Consumer<Minecraft> handler) {
        ClientTickEvents.START_CLIENT_TICK.register(handler::accept);
    }

    public static void onEndTick(Consumer<Minecraft> handler) {
        ClientTickEvents.END_CLIENT_TICK.register(handler::accept);
    }

    public static void onDisconnect(Runnable handler) {
        ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> handler.run());
    }

    public static void onExtractLevel(Runnable handler) {
        LevelRenderEvents.END_EXTRACTION.register(context -> handler.run());
    }
}

