package com.jaymoskingdoms;

import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * Andy (2026-12-01): "there should be more indication for heart increases". Every change in what one of MCA's folk feels
 * for a player (MCA's own chat, jokes and hugs, a gift, a quest, a compliment from {@link Hails}: all of it goes through
 * MCA's {@code Memories.modHearts}, {@code mixin.mca.McaHeartPopMixin}) is sent to that player, who sees "+1 ❤" (or "-1 ❤")
 * rise from the person's head and fade ({@code client.HeartPopsClient}), and beside their hearts in the talk wheel's middle.
 */
public final class HeartPops {
	/** Server to client: entity {@code id}'s hearts for you went up (or down) by {@code by}. */
	public record Shift(int id, int by) implements CustomPacketPayload {
		public static final Type<Shift> TYPE = new Type<>(JaymosKingdoms.id("heart_shift"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Shift> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.id);
				buf.writeVarInt(p.by);
			},
			buf -> new Shift(buf.readVarInt(), buf.readVarInt()));

		@Override
		public Type<Shift> type() {
			return TYPE;
		}
	}

	private HeartPops() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Shift.TYPE, Shift.CODEC);
	}

	/** {@code who}'s hearts for the player {@code playerId} changed by {@code by}: they're shown it, if they're about. */
	public static void shifted(Entity who, UUID playerId, int by) {
		if (by == 0 || !(who.level() instanceof ServerLevel level)) {
			return;
		}
		ServerPlayer player = level.getServer().getPlayerList().getPlayer(playerId);
		if (player != null && player.level() == level && ServerPlayNetworking.canSend(player, Shift.TYPE)) {
			ServerPlayNetworking.send(player, new Shift(who.getId(), by));
		}
	}
}
