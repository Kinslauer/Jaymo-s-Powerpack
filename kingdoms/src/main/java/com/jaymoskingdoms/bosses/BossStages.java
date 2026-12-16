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

	/**
	 * {@code bar}: the boss bar's id (the boss's own UUID); {@code boss}: its entity type's id; {@code stage} from 0.
	 * {@code shape}: how many stage gems ({@link #gems}) and how many equal parts the bar is notched into ({@link #parts}, 0 for
	 * {@link StagedBoss#STAGES}'s notches), packed by {@link #shape}.
	 */
	public record Stage(UUID bar, String boss, int stage, int color, boolean announce, int shape) implements CustomPacketPayload {
		public static final Type<Stage> TYPE = new Type<>(JaymosKingdoms.id("boss_stage"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Stage> CODEC = StreamCodec.composite(UUIDUtil.STREAM_CODEC, Stage::bar,
			ByteBufCodecs.STRING_UTF8, Stage::boss, ByteBufCodecs.VAR_INT, Stage::stage, ByteBufCodecs.INT, Stage::color, ByteBufCodecs.BOOL,
			Stage::announce, ByteBufCodecs.VAR_INT, Stage::shape, Stage::new);

		/** A {@link StagedBoss}'s: three gems, its own notches. */
		public Stage(UUID bar, String boss, int stage, int color, boolean announce) {
			this(bar, boss, stage, color, announce, BossStages.shape(3, 0));
		}

		@Override
		public Type<Stage> type() {
			return TYPE;
		}
	}

	/** Packs a bar's shape: {@code gems} stage gems (1-8), the bar notched into {@code parts} equal parts (0: a staged boss's). */
	public static int shape(int gems, int parts) {
		return Math.clamp(gems, 1, 8) << 8 | Math.clamp(parts, 0, 16);
	}

	public static int gems(int shape) {
		return Math.clamp(shape >> 8, 1, 8);
	}

	public static int parts(int shape) {
		return shape & 0xFF;
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Stage.TYPE, Stage.CODEC);
	}

	/**
	 * (2026-12-15) For other mods' bosses (Jaymo's Powers' Demon Lord, by reflection): shows {@code player} the staged bar for
	 * the boss bar {@code bar}, at {@code stage} (from 0) of {@code gems}, notched into {@code parts}; {@code announce} slides in
	 * the stage's banner. Its name is the lang key {@code entity.<boss>}, each stage's {@code boss.<boss>.stage<n>} (n from 1).
	 */
	public static void show(ServerPlayer player, UUID bar, String boss, int stage, int gems, int parts, int color, boolean announce) {
		send(player, new Stage(bar, boss, stage, color, announce, shape(gems, parts)));
	}

	/** Sends {@code stage} to {@code player}, if their game has this mod. */
	static void send(ServerPlayer player, Stage stage) {
		if (ServerPlayNetworking.canSend(player, Stage.TYPE)) {
			ServerPlayNetworking.send(player, stage);
		}
	}
}
