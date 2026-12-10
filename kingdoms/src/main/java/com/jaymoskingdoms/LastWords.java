package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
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
	/**
	 * "speaker/player" → the last line said to the player themselves, out of any talk with them (Andy's picks b1, b3: the
	 * hail wheel's Reply answers it, and a talk opened soon after starts on it).
	 */
	private static final Map<String, Heard> TO_YOU = new HashMap<>();
	/** "speaker/player" → when a remark of the speaker's was last marked as about the player; and as a dig at them. */
	private static final Map<String, Long> AIMED = new HashMap<>(), SLIGHTED = new HashMap<>();

	private LastWords() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HEARD.clear();
			TO_YOU.clear();
			AIMED.clear();
			SLIGHTED.clear();
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			String tail = "/" + handler.player.getUUID();
			HEARD.keySet().removeIf(k -> k.endsWith(tail));
			TO_YOU.keySet().removeIf(k -> k.endsWith(tail));
			AIMED.keySet().removeIf(k -> k.endsWith(tail));
			SLIGHTED.keySet().removeIf(k -> k.endsWith(tail));
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % PRUNE_TICKS != 0) {
				return;
			}
			long now = server.overworld().getGameTime();
			HEARD.values().removeIf(h -> now - h.at() > KEEP || now < h.at());
			TO_YOU.values().removeIf(h -> now - h.at() > KEEP || now < h.at());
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
		if (keyed(words, CONFRONT_ANSWER)) {
			// (Andy, 2026-12-09, a talk that "went nowhere") their answer to being confronted settles it: it isn't something
			// new to confront them over (it quoted their own words, so confronting it quoted the quote)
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

	/**
	 * {@code speaker} said {@code words} to {@code player} themselves (a bubble to them, an MCA villager's line to them), out
	 * of any talk between them: Reply on the hail wheel answers it for a while, and a talk opened soon after starts on it.
	 */
	public static void toYou(Entity speaker, ServerPlayer player, Component words) {
		if (speaker == player || keyed(words, CONFRONT_ANSWER) || Conversations.talking(player, speaker)) {
			return;
		}
		TO_YOU.put(key(speaker.getUUID(), player.getUUID()), new Heard(words, player.level().getGameTime(), false, false));
	}

	/** The last line {@code speaker} said to {@code player} themselves, within {@code ticks}; null if none. */
	public static @Nullable Component toYou(Entity speaker, ServerPlayer player, long ticks) {
		Heard h = TO_YOU.get(key(speaker.getUUID(), player.getUUID()));
		long now = player.level().getGameTime();
		return h == null || now - h.at() > ticks || now < h.at() ? null : h.words();
	}

	/** {@code speaker}'s last line to {@code player} has been answered, or taken up in a talk: it's not answered again. */
	public static void answeredToYou(Entity speaker, ServerPlayer player) {
		TO_YOU.remove(key(speaker.getUUID(), player.getUUID()));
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

	/** What every answer to a Confront has in its lang key ({@code dialogue.chat.jaymoskingdoms.confront.<kind>...}). */
	public static final String CONFRONT_ANSWER = "jaymoskingdoms.confront.";

	/**
	 * Whether {@code words} is (or carries, in its parts or what's put into it) a line whose lang key has {@code part} in it:
	 * a dialect's key and a goblin's broken line keep the plain key inside them.
	 */
	public static boolean keyed(@Nullable Component words, String part) {
		return keyed(words, part, 0);
	}

	private static boolean keyed(@Nullable Component words, String part, int depth) {
		if (words == null || depth > 6) {
			return false;
		}
		if (words.getContents() instanceof TranslatableContents t) {
			if (t.getKey().contains(part)) {
				return true;
			}
			for (Object arg : t.getArgs()) {
				if (arg instanceof Component c && keyed(c, part, depth + 1) || arg instanceof String str && str.contains(part)) {
					return true;
				}
			}
		}
		for (Component sibling : words.getSiblings()) {
			if (keyed(sibling, part, depth + 1)) {
				return true;
			}
		}
		return false;
	}

	/** {@code player} has had it out with {@code speaker} over what they said: it isn't brought up again. */
	static void settled(Entity speaker, ServerPlayer player) {
		String k = key(speaker.getUUID(), player.getUUID());
		HEARD.remove(k);
		AIMED.remove(k);
		SLIGHTED.remove(k);
	}
}
