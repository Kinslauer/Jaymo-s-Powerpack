package com.jaymospowers.compat;

import com.jaymospowers.JaymosPowers;
import io.netty.buffer.ByteBuf;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

/**
 * The server's world, told apart from the worlds it had before (Andy, 2026-12-23: Ember's Atlas showed the last Deck
 * world's land and a village over today's ocean, because it keeps one map per server address). Each player is sent a
 * stamp as they join, before their map opens: the world's seed and when it was made. The client side
 * ({@code client.EmbersAtlasWorlds}) starts the map afresh when the stamp is not the one it saw last time on that server.
 * <p>
 * When the world was made is written in the world's own folder ({@code jaymospowers/world_made.txt}) the first time the
 * server starts with it: a world made before this was added takes the day it first started with it.
 */
public final class WorldStamp {
	/** The stamp: the seed and when the world was made, as text (only ever compared). */
	public record Stamp(String stamp) implements CustomPacketPayload {
		public static final Type<Stamp> TYPE = new Type<>(JaymosPowers.id("world_stamp"));
		public static final StreamCodec<ByteBuf, Stamp> CODEC = ByteBufCodecs.stringUtf8(256).map(Stamp::new, Stamp::stamp);

		@Override
		public Type<Stamp> type() {
			return TYPE;
		}
	}

	/** This server's stamp, set when it starts. */
	private static volatile String current = "";

	private WorldStamp() {
	}

	/** Called from {@code JaymosPowers.onInitialize}. */
	public static void init() {
		PayloadTypeRegistry.clientboundConfiguration().register(Stamp.TYPE, Stamp.CODEC);
		ServerLifecycleEvents.SERVER_STARTED.register(server -> current = stamp(server));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> current = "");
		ServerConfigurationConnectionEvents.CONFIGURE.register((handler, server) -> {
			if (!current.isEmpty() && ServerConfigurationNetworking.canSend(handler, Stamp.TYPE)) {
				ServerConfigurationNetworking.send(handler, new Stamp(current));
			}
		});
	}

	/** This server's stamp; empty while none is running. */
	public static String current() {
		return current;
	}

	/** The seed and when the world was made (written now if no time was kept for it yet). */
	static String stamp(MinecraftServer server) {
		long seed = server.overworld().getSeed();
		Path file = server.getWorldPath(LevelResource.ROOT).resolve(JaymosPowers.MOD_ID).resolve("world_made.txt");
		String made;
		try {
			if (Files.exists(file)) {
				made = Files.readString(file, StandardCharsets.UTF_8).strip();
			} else {
				made = Instant.now().toString();
				Files.createDirectories(file.getParent());
				Files.writeString(file, made + "\n", StandardCharsets.UTF_8);
			}
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("Couldn't keep when this world was made in {}", file, e);
			made = "";
		}
		return seed + "@" + made;
	}
}
