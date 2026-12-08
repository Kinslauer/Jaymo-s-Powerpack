package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-07, a purist's "You can always tell a Nightborn. It's the smell." said as he walked past): "I heard him
 * say that about me, this is one of many things i'd like to be able to address in the wheel before an introduction".
 * What each speaker last said within each player's hearing, and whether it was about that player, so the stranger's
 * Confront ({@link IntroTones}) answers the words that were actually said.
 *
 * <p>Fed by {@link Speech} (every bubble a player is sent: words said aloud near them, to them, or overheard) and by MCA's
 * villager lines to a player ({@code mixin/mca/McaMessageMixin}), the same lines the client remembers for Confront's
 * label ({@code client/SpeechBubbles#lastHeard}). A line is
 * {@linkplain #aimed aimed} at a player when it was a remark on them: one of the {@link Mentions} (their gear, their
 * blood, their marks, their smell); and a {@linkplain #slighted slight} when it was a dig: a purist's jeer or shove
 * ({@link Purists}), a mutter or a shrinking away over their blood ({@link Prejudice}), a sneer at their smell
 * ({@link Stench}), a shopkeeper's eye on their marks ({@link KarmaMarks}), a cold refusal of their name
 * ({@link IntroTones}). Lines are kept for {@link #KEEP} ticks.
 */
public final class LastWords {
	/** How long (ticks) a line is remembered as the last thing they said to or near you. */
	static final long KEEP = 20L * 60 * 5;
	/** A remark is marked as about a player within this many ticks of being said (either order). */
	static final long AIM_WINDOW = 40L;
	/** How often (ticks) old lines are cleared out. */
	static final int PRUNE_TICKS = 1200;

	/**
	 * What a speaker said in a player's hearing: the words, when, whether they were about that player ({@link #aimed}), and
	 * whether they were a dig at them ({@link #slighted}: a jeer, a mutter about their blood, a sneer at their smell, a
	 * cold refusal).
	 */
	public record Heard(Component words, long at, boolean aimed, boolean slight) {
	}

	/** "speaker/player" → the last line heard. */
	private static final Map<String, Heard> HEARD = new HashMap<>();
	/** "speaker/player" → when a remark of the speaker's was last marked as about the player; and as a dig at them. */
	private static final Map<String, Long> AIMED = new HashMap<>(), SLIGHTED = new HashMap<>();

	private LastWords() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HEARD.clear();
			AIMED.clear();
			SLIGHTED.clear();
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			String tail = "/" + handler.player.getUUID();
			HEARD.keySet().removeIf(k -> k.endsWith(tail));
			AIMED.keySet().removeIf(k -> k.endsWith(tail));
			SLIGHTED.keySet().removeIf(k -> k.endsWith(tail));
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % PRUNE_TICKS != 0) {
				return;
			}
			long now = server.overworld().getGameTime();
			HEARD.values().removeIf(h -> now - h.at() > KEEP || now < h.at());
			AIMED.values().removeIf(at -> now - at > KEEP || now < at);
			SLIGHTED.values().removeIf(at -> now - at > KEEP || now < at);
		});
	}

	private static String key(UUID speaker, UUID player) {
		return speaker + "/" + player;
	}

	/** {@code player} heard {@code speaker} say {@code words} (a bubble sent to them, or an MCA villager's line to them). */
	public static void heard(Entity speaker, ServerPlayer player, Component words) {
		if (speaker == player) {
			return;
		}
		long now = player.level().getGameTime();
		String k = key(speaker.getUUID(), player.getUUID());
		Heard last = HEARD.get(k);
		if (last != null && last.at() == now && last.words().getString().equals(words.getString())) {
			// (the same line sent twice in a tick: said to them and overheard)
			return;
		}
		HEARD.put(k, new Heard(words, now, near(AIMED, k, now) || near(SLIGHTED, k, now), near(SLIGHTED, k, now)));
	}

	/** What {@code speaker} said to or near {@code player} just now was about {@code player}: a remark on them. */
	public static void aimed(Entity speaker, ServerPlayer player) {
		mark(speaker, player, false);
	}

	/** What {@code speaker} said to or near {@code player} just now was a dig at {@code player}. */
	public static void slighted(Entity speaker, ServerPlayer player) {
		mark(speaker, player, true);
	}

	private static void mark(Entity speaker, ServerPlayer player, boolean slight) {
		long now = player.level().getGameTime();
		String k = key(speaker.getUUID(), player.getUUID());
		(slight ? SLIGHTED : AIMED).put(k, now);
		Heard last = HEARD.get(k);
		if (last != null && Math.abs(now - last.at()) <= AIM_WINDOW) {
			HEARD.put(k, new Heard(last.words(), last.at(), true, last.slight() || slight));
		}
	}

	private static boolean near(Map<String, Long> marks, String k, long now) {
		Long at = marks.get(k);
		return at != null && Math.abs(now - at) <= AIM_WINDOW;
	}

	/** The last thing {@code speaker} said in {@code player}'s hearing, within {@link #KEEP}; null if nothing. */
	public static @Nullable Heard last(Entity speaker, ServerPlayer player) {
		Heard h = HEARD.get(key(speaker.getUUID(), player.getUUID()));
		long now = player.level().getGameTime();
		return h == null || now - h.at() > KEEP || now < h.at() ? null : h;
	}

	/** {@code player} has had it out with {@code speaker} over what they said: it isn't brought up again. */
	static void settled(Entity speaker, ServerPlayer player) {
		String k = key(speaker.getUUID(), player.getUUID());
		HEARD.remove(k);
		AIMED.remove(k);
		SLIGHTED.remove(k);
	}
}
