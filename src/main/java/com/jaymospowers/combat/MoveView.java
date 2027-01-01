package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import io.netty.buffer.ByteBuf;
import java.util.Map;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/**
 * The moves seen from outside (Andy, 2026-12-31: "I like the freecam shots … that should happen during gameplay for certain moves so
 * players can see their animations if they play in first person. and it can be toggled off if they always want the FPP"): a player in
 * first person who throws one sees it from beside themselves ({@code MoveCamera}, which also has the switch). Here is only which
 * moves, and for how long: whatever has a name in {@link #MOVES} is shown as {@link Flourish#note} hears of it, and any other move
 * calls {@link #show} as it starts.
 *
 * <p>Only moves of the whole body, told of as they begin: not those that want aiming all through, or those thrown every few seconds.
 * Costs one small packet a move, to whoever threw it, and nothing between.
 */
public final class MoveView {
	/** Each move's name in {@link Flourish}, and how long it's watched (ticks). One told of again while it's on (Rain Storm's every volley) is watched on. */
	private static final Map<String, Integer> MOVES = Map.ofEntries(
		Map.entry("arsenal:million_stab", 20), Map.entry("arsenal:dance_macabre", 24), Map.entry("arsenal:real_impact", 18),
		Map.entry("arsenal:fireworks", 16), Map.entry("arsenal:gun_stinger", 16), Map.entry("arsenal:honeycomb", 32),
		Map.entry("arsenal:rain_storm", 14), Map.entry("arsenal:mustang_vault", 16),
		Map.entry("darktide:wheel_kick", 18), Map.entry("darktide:starfall", 18), Map.entry("darktide:earth_shatter", 16),
		Map.entry("darktide:deep_stinger", 18));

	/** Server → whoever threw a move: watch it for {@code ticks}. */
	public record Shot(int ticks) implements CustomPacketPayload {
		public static final Type<Shot> TYPE = new Type<>(JaymosPowers.id("move_view"));
		public static final StreamCodec<ByteBuf, Shot> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Shot::ticks, Shot::new);

		@Override
		public Type<Shot> type() {
			return TYPE;
		}
	}

	private MoveView() {
	}

	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Shot.TYPE, Shot.CODEC);
	}

	/** {@code player} did the move called {@code kind}. */
	static void noted(ServerPlayer player, String kind) {
		Integer ticks = MOVES.get(kind);
		if (ticks != null) {
			show(player, ticks);
		}
	}

	/** {@code player} has just begun a move worth seeing from outside for {@code ticks}. */
	public static void show(ServerPlayer player, int ticks) {
		if (player.connection != null && ServerPlayNetworking.canSend(player, Shot.TYPE)) {
			ServerPlayNetworking.send(player, new Shot(ticks));
		}
	}
}
