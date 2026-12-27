package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * A few words when it counts (Andy's pick, 2026-12-27, over the full silence {@link Karma} kept since 2026-12-02): after a
 * deed that really weighs, one line and a colour, then it's gone. No bar and no number, so you know it mattered but not how
 * much, and never which of the two darks a cruel one fed. Small things (a coin to a beggar, a lie, a theft) still pass
 * without a word, and so does what {@link #SILENT} names. The marks and the crows ({@link KarmaMarks}) stay.
 */
public final class DeedWords {
	/** What a deed has to weigh for a word: light, malice, blood. */
	static final float LIGHT = 3.0F, MALICE = 4.0F, BLOOD = 4.0F;
	/** Smaller deeds that get their word all the same: a life held in your hands. */
	private static final Set<String> TOLD = Set.of("spared", "moment_raider", "moment_fire", "moment_guard");
	/** Dark in Karma's books, but nothing to be told off for. */
	private static final Set<String> SILENT = Set.of("escape", "outlawed", "wildfire", "stranger_gentle", "stranger_ruthless");
	/** Deeds with lines of their own (lang {@code karma.jaymoskingdoms.word.<deed>.<n>}); the rest say {@code kind} or {@code cruel}. */
	private static final Set<String> OWN = Set.of("spared", "struck_yielded", "murder", "child", "lawman", "deed_save", "deed_rescue", "kept_word", "broken_word", "arson",
		"foul_well", "hurt_child", "cheat");
	static final int LINES = 3;
	/** Deeds this close together (ticks) are one, the heaviest; and there's this long at least between two words. */
	private static final int GATHER = 12, APART = 100;

	private record Deed(int way, float weight, String why, long at) {
	}

	private static final Map<UUID, Deed> PENDING = new HashMap<>();
	private static final Map<UUID, Long> SAID = new HashMap<>();

	private DeedWords() {
	}

	/** Server → client: {@code words}, and which end of the line they're nearer ({@link Weighs}). */
	public record Show(int way, Component words) implements CustomPacketPayload {
		public static final Type<Show> TYPE = new Type<>(JaymosKingdoms.id("deed_words"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Show> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeByte(p.way);
			ComponentSerialization.STREAM_CODEC.encode(buf, p.words);
		}, buf -> new Show(buf.readByte(), ComponentSerialization.STREAM_CODEC.decode(buf)));

		@Override
		public Type<Show> type() {
			return TYPE;
		}
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Show.TYPE, Show.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(DeedWords::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			PENDING.clear();
			SAID.clear();
		});
	}

	static void light(ServerPlayer player, float n, String why) {
		weighed(player, 1, n, LIGHT, why);
	}

	static void malice(ServerPlayer player, float n, String why) {
		weighed(player, -1, n, MALICE, why);
	}

	static void blood(ServerPlayer player, float n, String why) {
		weighed(player, -1, n, BLOOD, why);
	}

	/** Whether a deed of {@code n} done for {@code why} gets a word, {@code least} being the least that does. */
	static boolean told(float n, float least, String why) {
		return !SILENT.contains(why) && (n >= least || TOLD.contains(why));
	}

	private static void weighed(ServerPlayer player, int way, float n, float least, String why) {
		if (!told(n, least, why)) {
			return;
		}
		Deed had = PENDING.get(player.getUUID());
		if (had == null || n > had.weight) {
			PENDING.put(player.getUUID(), new Deed(way, n, why, had == null ? player.level().getGameTime() : had.at));
		}
	}

	private static void tick(MinecraftServer server) {
		if (PENDING.isEmpty()) {
			return;
		}
		PENDING.entrySet().removeIf(e -> {
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player == null) {
				return true;
			}
			long now = player.level().getGameTime();
			Deed d = e.getValue();
			// (after the scene, not over it)
			if (now >= d.at && now - d.at < GATHER || StoryScenes.playing(player) || now >= SAID.getOrDefault(e.getKey(), Long.MIN_VALUE) && now - SAID.getOrDefault(e.getKey(), -100000L) < APART) {
				return false;
			}
			SAID.put(e.getKey(), now);
			if (ServerPlayNetworking.canSend(player, Show.TYPE)) {
				ServerPlayNetworking.send(player, new Show(d.way, words(player, d)));
			}
			return true;
		});
	}

	private static Component words(ServerPlayer player, Deed d) {
		String deed = OWN.contains(d.why) ? d.why : d.way > 0 ? "kind" : "cruel";
		return Component.translatable("karma.jaymoskingdoms.word." + deed + "." + player.getRandom().nextInt(LINES));
	}
}
