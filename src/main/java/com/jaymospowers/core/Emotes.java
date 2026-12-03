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
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;

/**
 * Emotes from the ] wheel (Andy, 2026-12-01: "] should give you a wheel, for now it can have two sides, the heritage
 * ability, and emotes, for sitting and a wave"). Sitting is the Sit key's own ({@link Sitting}); the wave is here: the
 * main hand up and side to side for {@link #WAVE_TICKS}, seen by everyone ({@link #WAVING}, drawn by the client's
 * {@code EmotePose}). The taunt (stylish combat patch 2, Andy 2026-12-02: "a taunt emote accessed through ], that works
 * the way [the game's] do. Increasing meter and drawing attention. It should play a different quip every time") is
 * {@code combat.Taunt}'s: here only its beckon, {@link #TAUNT_TICKS} long, seen by everyone ({@link #TAUNTING}).
 * <p>
 * Andy (2026-12-03): "can we get more emotes? this clap has an actual sound effect. can be used and spammed like actual
 * clapping, and maybe add a whistle, that would also have gameplay usage in attracting npcs to your location". The
 * <b>clap</b>: hands up in front and brought together with a real clap ({@link #CLAP_SOUND}, CC0 recordings, see
 * {@code sounds/emote/CREDITS.txt}); a tap of ] repeats the last pick, so mashing ] claps as fast as you like, down to
 * {@link #CLAP_GAP} ticks apart. The hands stay up {@link #CLAP_HOLD} ticks after the last clap ({@link #CLAPPED}). The
 * <b>whistle</b>: fingers to the lips and a loud call ({@link #WHISTLE_SOUND}), at most every {@link #WHISTLE_GAP} ticks
 * ({@link #WHISTLING}). Both are heard by Jaymo's Kingdoms' ears when it's there ({@code KingdomsCompat#emoteHeard}):
 * a whistle brings villagers over to you, and monsters, outlaws and guards to look; a clap turns heads.
 */
public final class Emotes {
	/** The emotes, as sent from the wheel. */
	public static final int WAVE = 0, TAUNT = 1, CLAP = 2, WHISTLE = 3;
	/** How long a wave and a taunt's beckon last (ticks). */
	public static final int WAVE_TICKS = 40, TAUNT_TICKS = 30;
	/** Claps no closer than this (ticks); the hands stay up this long after the last one; a hand comes back out over this (ticks). */
	public static final int CLAP_GAP = 3, CLAP_HOLD = 16, CLAP_OPEN = 4;
	/** A whistle's pose (ticks), and the least time between whistles (ticks). */
	public static final int WHISTLE_TICKS = 26, WHISTLE_GAP = 30;
	/** How loud a clap and a whistle are (a volume over 1 carries further: 16 blocks a unit). */
	static final float CLAP_VOLUME = 1.0F, WHISTLE_VOLUME = 2.5F;
	static final SoundEvent CLAP_SOUND = SoundEvent.createVariableRangeEvent(JaymosPowers.id("emote.clap"));
	static final SoundEvent WHISTLE_SOUND = SoundEvent.createVariableRangeEvent(JaymosPowers.id("emote.whistle"));

	/** When this player last clapped (game time). Synced to everyone; taken off once the hands are down. */
	public static final AttachmentType<Long> CLAPPED = AttachmentRegistry.create(JaymosPowers.id("clapped"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));

	/** When this player began whistling (game time). Synced to everyone; taken off once it's done. */
	public static final AttachmentType<Long> WHISTLING = AttachmentRegistry.create(JaymosPowers.id("whistling"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));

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

	/** Who has an emote showing, and when each kind ends (game time, by {@link #WAVE} .. {@link #WHISTLE}; 0: none). */
	private static final Map<UUID, long[]> ENDS = new HashMap<>();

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
		long now = player.level().getGameTime();
		if (kind == TAUNT) {
			if (com.jaymospowers.combat.Taunt.taunt(player)) {
				player.setAttached(TAUNTING, now);
				end(player, TAUNT, now + TAUNT_TICKS);
			}
			return;
		}
		if (kind < WAVE || kind > WHISTLE || !player.isAlive() || player.isSpectator() || com.jaymospowers.core.wounds.Downed.isDowned(player)) {
			return;
		}
		switch (kind) {
			case CLAP -> {
				Long last = player.getAttached(CLAPPED);
				if (last != null && now - last < CLAP_GAP && now >= last) {
					return;
				}
				player.setAttached(CLAPPED, now);
				end(player, CLAP, now + CLAP_HOLD);
				sound(player, CLAP_SOUND, CLAP_VOLUME, 1.0F);
				com.jaymospowers.compat.KingdomsCompat.emoteHeard(player, "clap");
			}
			case WHISTLE -> {
				Long last = player.getAttached(WHISTLING);
				if (last != null && now - last < WHISTLE_GAP && now >= last) {
					return;
				}
				player.setAttached(WHISTLING, now);
				end(player, WHISTLE, now + WHISTLE_TICKS);
				sound(player, WHISTLE_SOUND, WHISTLE_VOLUME, 1.0F);
				com.jaymospowers.compat.KingdomsCompat.emoteHeard(player, "whistle");
			}
			default -> {
				player.setAttached(WAVING, now);
				end(player, WAVE, now + WAVE_TICKS);
			}
		}
	}

	/** {@code player}'s emote {@code kind} shows until {@code until} (game time). */
	private static void end(ServerPlayer player, int kind, long until) {
		ENDS.computeIfAbsent(player.getUUID(), id -> new long[WHISTLE + 1])[kind] = until;
	}

	/** A sound from {@code player}'s head, heard by everyone near (themselves too), its pitch a little different each time. */
	private static void sound(ServerPlayer player, SoundEvent sound, float volume, float pitch) {
		float p = pitch + (player.getRandom().nextFloat() - 0.5F) * 0.12F;
		player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), sound, SoundSource.PLAYERS, volume, p);
	}

	/** The attachment that shows emote {@code kind}. */
	private static AttachmentType<Long> shown(int kind) {
		return switch (kind) {
			case TAUNT -> TAUNTING;
			case CLAP -> CLAPPED;
			case WHISTLE -> WHISTLING;
			default -> WAVING;
		};
	}

	private static void tick(MinecraftServer server) {
		for (Iterator<Map.Entry<UUID, long[]>> it = ENDS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, long[]> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player == null) {
				it.remove();
				continue;
			}
			long now = player.level().getGameTime();
			long[] ends = e.getValue();
			boolean any = false;
			for (int kind = 0; kind < ends.length; kind++) {
				if (ends[kind] == 0L) {
					continue;
				}
				if (now >= ends[kind] || !player.isAlive()) {
					player.removeAttached(shown(kind));
					ends[kind] = 0L;
				} else {
					any = true;
				}
			}
			if (!any) {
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

	/** How long since {@code player}'s last clap (ticks), or -1 when their hands aren't up to clap. */
	public static float clapping(Player player, float partialTicks) {
		Long since = player.getAttached(CLAPPED);
		if (since == null) {
			return -1.0F;
		}
		float t = player.level().getGameTime() - since + partialTicks;
		return t >= 0.0F && t < CLAP_HOLD ? t : -1.0F;
	}

	/** How far into a whistle {@code player} is (ticks), or -1 when they aren't whistling. */
	public static float whistling(Player player, float partialTicks) {
		Long since = player.getAttached(WHISTLING);
		if (since == null) {
			return -1.0F;
		}
		float t = player.level().getGameTime() - since + partialTicks;
		return t >= 0.0F && t < WHISTLE_TICKS ? t : -1.0F;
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
