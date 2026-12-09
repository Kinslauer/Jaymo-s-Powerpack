package com.jaymoskingdoms;

import io.netty.buffer.ByteBuf;
import java.util.Collection;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/**
 * Creatures outlined through walls on one player's screen only, for a while: the foes in a Thief's Smoke Screen
 * ({@link SmokeScreen}) and the ones a Tinkerer's Siege Mark picked ({@link SiegeMark}). The client keeps each one until its
 * time runs out ({@code client/ScreenGlowClient}); a later word for the same one only ever lengthens it.
 */
public final class ScreenGlow {
	/** The creatures (entity ids) to outline, and for how long from now (ticks). */
	public record Show(List<Integer> ids, int ticks) implements CustomPacketPayload {
		public static final Type<Show> TYPE = new Type<>(JaymosKingdoms.id("screen_glow"));
		public static final StreamCodec<ByteBuf, Show> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(256)), Show::ids, ByteBufCodecs.VAR_INT, Show::ticks, Show::new);

		@Override
		public Type<Show> type() {
			return TYPE;
		}
	}

	private ScreenGlow() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Show.TYPE, Show.CODEC);
	}

	/** {@code ids} glow on {@code viewer}'s screen for {@code ticks}. */
	public static void show(ServerPlayer viewer, Collection<Integer> ids, int ticks) {
		if (!ids.isEmpty() && ServerPlayNetworking.canSend(viewer, Show.TYPE)) {
			ServerPlayNetworking.send(viewer, new Show(List.copyOf(ids).subList(0, Math.min(ids.size(), 256)), ticks));
		}
	}
}
