package com.jaymoskingdoms;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/**
 * Which life a player is on, for their map (Andy, 2026-12-31: "death markers from past lives need to be removed", and his
 * picks: every marker the old life made goes, his own pins too, and the explored map is wiped with the life). The server
 * tells the player's game the id of their present life ({@link Recollections#life}) as they join and the moment a new one
 * begins ({@link LifeStory#reincarnateAnew}); the game keeps the last one it saw for each map, and a different one wipes
 * that map and its markers (the client's {@code EmbersLives}, with Ember's Atlas).
 */
public final class LifeMarks {
	/** Server → player: the id their present life is known by. */
	public record Life(String id) implements CustomPacketPayload {
		public static final Type<Life> TYPE = new Type<>(JaymosKingdoms.id("life_marks"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Life> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Life::id, Life::new);

		@Override
		public Type<Life> type() {
			return TYPE;
		}
	}

	private LifeMarks() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Life.TYPE, Life.CODEC);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> send(handler.player));
	}

	/**
	 * (From {@link LifeStory#reincarnateAnew}, once the new life is counted, and {@link KeptLives#bringBack}) {@code player} is
	 * on another life now: the map their game keeps for them starts over.
	 */
	static void lifeChanged(ServerPlayer player) {
		send(player);
	}

	private static void send(ServerPlayer player) {
		if (ServerPlayNetworking.canSend(player, Life.TYPE)) {
			ServerPlayNetworking.send(player, new Life(Recollections.life(player).toString()));
		}
	}
}
