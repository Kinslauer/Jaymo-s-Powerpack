package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * Emotes from the ] wheel (Andy, 2026-12-01: "] should give you a wheel, for now it can have two sides, the heritage
 * ability, and emotes, for sitting and a wave"). Sitting is the Sit key's own ({@link Sitting}); the wave is here: the
 * main hand up and side to side for {@link #WAVE_TICKS}, seen by everyone ({@link #WAVING}, drawn by the client's
 * {@code EmotePose}). The taunt (stylish combat patch 2, Andy 2026-12-02: "a taunt emote accessed through ], that works
 * the way [the game's] do. Increasing meter and drawing attention. It should play a different quip every time") is
 * {@code combat.Taunt}'s: here only its beckon, {@link #TAUNT_TICKS} long, seen by everyone ({@link #TAUNTING}).
 */
public final class Emotes {
	/** The emotes, as sent from the wheel. */
	public static final int WAVE = 0, TAUNT = 1;
	/** How long a wave and a taunt's beckon last (ticks). */
	public static final int WAVE_TICKS = 40, TAUNT_TICKS = 30;

	/** When this player began a taunt's beckon (game time). Synced to everyone; taken off once it's done. */
	public static final AttachmentType<Long> TAUNTING = AttachmentRegistry.create(JaymosPowers.id("taunting"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));

	/** When this player began waving (game time). Synced to everyone, so all see it; taken off once the wave is done. */
	public static final AttachmentType<Long> WAVING = AttachmentRegistry.create(JaymosPowers.id("waving"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));

	/** Client → server: play emote {@code kind}. */
	public record Play(int kind) implements CustomPacketPayload {
		public static final Type<Play> TYPE = new Type<>(JaymosPowers.id("emote"));
		public static final StreamCodec<ByteBuf, Play> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Play::kind, Play::new);

		@Override
		public Type<Play> type() {
			return TYPE;
		}
	}

	/** Wavers and when their wave ends (game time). */
	private static final Map<UUID, Long> ENDS = new HashMap<>();

	private Emotes() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Play.TYPE, Play.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Play.TYPE, (payload, ctx) -> play(ctx.player(), payload.kind()));
		ServerTickEvents.END_SERVER_TICK.register(Emotes::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> ENDS.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> ENDS.clear());
	}

	private static void play(ServerPlayer player, int kind) {
		if (kind == TAUNT) {
			if (com.jaymospowers.combat.Taunt.taunt(player)) {
				long now = player.level().getGameTime();
				player.setAttached(TAUNTING, now);
				ENDS.put(player.getUUID(), now + TAUNT_TICKS);
			}
			return;
		}
		if (kind != WAVE || !player.isAlive() || player.isSpectator() || com.jaymospowers.core.wounds.Downed.isDowned(player)) {
			return;
		}
		long now = player.level().getGameTime();
		player.setAttached(WAVING, now);
		ENDS.put(player.getUUID(), now + WAVE_TICKS);
	}

	private static void tick(MinecraftServer server) {
		for (Iterator<Map.Entry<UUID, Long>> it = ENDS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Long> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player == null) {
				it.remove();
			} else if (player.level().getGameTime() >= e.getValue() || !player.isAlive()) {
				player.removeAttached(WAVING);
				player.removeAttached(TAUNTING);
				it.remove();
			}
		}
	}

	/** How far into a taunt's beckon {@code player} is (ticks), or -1 when they aren't taunting. */
	public static float taunting(Player player, float partialTicks) {
		Long since = player.getAttached(TAUNTING);
		if (since == null) {
			return -1.0F;
		}
		float t = player.level().getGameTime() - since + partialTicks;
		return t >= 0.0F && t < TAUNT_TICKS ? t : -1.0F;
	}

	/** How far into their wave {@code player} is (ticks), or -1 when they aren't waving. */
	public static float waving(Player player, float partialTicks) {
		Long since = player.getAttached(WAVING);
		if (since == null) {
			return -1.0F;
		}
		float t = player.level().getGameTime() - since + partialTicks;
		return t >= 0.0F && t < WAVE_TICKS ? t : -1.0F;
	}
}
