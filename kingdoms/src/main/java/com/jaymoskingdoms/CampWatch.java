package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.server.MinecraftServer;
import org.jspecify.annotations.Nullable;

/**
 * Andy's camp raid pick c1 (2026-12-25): <b>a camp that lost a captive</b>. For {@link #WARY_TICKS} after someone gets loose
 * from its chains ({@link #lost}), it doubles the watch on its posts ({@link CampPosts}: a second man at each watch post's
 * foot, two at the gate by day and four by night, the wall pair by night too) and keeps its other captives closer and
 * tighter: no outings off the stake ({@link CaptiveOutings}), and slipping a shackle takes twice as long ({@link StoryHard}).
 * Kept on the overworld, so it lasts a restart.
 */
final class CampWatch {
	/** Two days. */
	static final long WARY_TICKS = 48000L;
	/** (a3) A camp that beat a raid holds it against that realm this long. */
	static final long GRUDGE_TICKS = 24000L * 10;

	/** Camp id → the game time it's wary until. */
	static final AttachmentType<Map<String, Long>> WARY = AttachmentRegistry.create(JaymosKingdoms.id("camp_wary"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	/** (a3) "camp/realm" → the game time the camp holds a grudge against the realm until. */
	static final AttachmentType<Map<String, Long>> GRUDGES = AttachmentRegistry.create(JaymosKingdoms.id("camp_grudges"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	private CampWatch() {
	}

	/** Someone got loose from camp {@code camp}'s chains just now. */
	static void lost(MinecraftServer server, int camp) {
		var level = Factions.level(server);
		long now = level.getGameTime();
		Map<String, Long> all = new HashMap<>(level.getAttachedOrElse(WARY, Map.of()));
		// (the long gone fall off as another is put in)
		all.values().removeIf(until -> until < now);
		all.put(Integer.toString(camp), now + WARY_TICKS);
		level.setAttached(WARY, Map.copyOf(all));
	}

	/** (a3) Camp {@code camp} beat a raid from realm {@code realm}: it holds a grudge against it, and raids it more. */
	static void grudge(MinecraftServer server, int camp, int realm) {
		var level = Factions.level(server);
		long now = level.getGameTime();
		Map<String, Long> all = new HashMap<>(level.getAttachedOrElse(GRUDGES, Map.of()));
		all.values().removeIf(until -> until < now);
		all.put(camp + "/" + realm, now + GRUDGE_TICKS);
		level.setAttached(GRUDGES, Map.copyOf(all));
	}

	/** (a3) The realm camp {@code camp} holds a grudge against just now (the latest, if more than one), or -1. */
	static int grudge(@Nullable MinecraftServer server, int camp) {
		if (server == null) {
			return -1;
		}
		var level = Factions.level(server);
		long now = level.getGameTime(), best = -1L;
		int realm = -1;
		for (Map.Entry<String, Long> e : level.getAttachedOrElse(GRUDGES, Map.<String, Long>of()).entrySet()) {
			String[] p = e.getKey().split("/");
			if (p.length == 2 && p[0].equals(Integer.toString(camp)) && e.getValue() > now && e.getValue() > best) {
				best = e.getValue();
				try {
					realm = Integer.parseInt(p[1]);
				} catch (NumberFormatException x) {
					realm = -1;
				}
			}
		}
		return realm;
	}

	/** Camp {@code camp} lost a captive within the last two days. */
	static boolean wary(@Nullable MinecraftServer server, int camp) {
		if (server == null || camp < 0) {
			return false;
		}
		var level = Factions.level(server);
		Long until = level.getAttachedOrElse(WARY, Map.of()).get(Integer.toString(camp));
		return until != null && level.getGameTime() < until;
	}
}
