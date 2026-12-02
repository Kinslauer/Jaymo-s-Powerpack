package com.jaymoskingdoms.bosses;

import com.jaymoskingdoms.JaymosKingdoms;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/**
 * Tells a player's game which boss bar belongs to a {@link StagedBoss} and which stage it is in, so the client draws its
 * staged bar (notches, a trail of health just lost, three stage gems and the stage's name, {@code StagedBossBars}); with
 * {@code announce} the boss has just changed stage and the stage banner slides in. Ported from Celestial Ascent by lonitys
 * (GNU GPL v3; see {@code licenses/celestialascent/NOTICE}).
 */
public final class BossStages {
	private BossStages() {
	}

	/** {@code bar}: the boss bar's id (the boss's own UUID); {@code boss}: its entity type's id; {@code stage} from 0. */
	public record Stage(UUID bar, String boss, int stage, int color, boolean announce) implements CustomPacketPayload {
		public static final Type<Stage> TYPE = new Type<>(JaymosKingdoms.id("boss_stage"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Stage> CODEC = StreamCodec.composite(UUIDUtil.STREAM_CODEC, Stage::bar,
			ByteBufCodecs.STRING_UTF8, Stage::boss, ByteBufCodecs.VAR_INT, Stage::stage, ByteBufCodecs.INT, Stage::color, ByteBufCodecs.BOOL,
			Stage::announce, Stage::new);

		@Override
		public Type<Stage> type() {
			return TYPE;
		}
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Stage.TYPE, Stage.CODEC);
	}

	/** Sends {@code stage} to {@code player}, if their game has this mod. */
	static void send(ServerPlayer player, Stage stage) {
		if (ServerPlayNetworking.canSend(player, Stage.TYPE)) {
			ServerPlayNetworking.send(player, stage);
		}
	}
}
