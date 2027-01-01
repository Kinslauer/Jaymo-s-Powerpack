package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;

/**
 * Andy (2026-12-07, a clip): "villagers seem to rush over their mentions, saying something, then instantly commenting on
 * something else, instead of waiting for your response then switching topics."
 * <p>
 * A mention is something said to a player unasked: a remark on what they wear ({@link GearTalk}), on their blood
 * ({@link Prejudice}). Once made it stands open ({@link #made}): the one who made it brings up nothing else unasked, and
 * nobody else remarks to that player either ({@link #may}), until the player answers it or it lapses. Any word said back
 * to them through a hail ({@link Hails}), or a talk opened with them ({@link Conversations#talking},
 * {@link Approaches#talking}), answers it; then they leave a beat ({@link #SWITCH}) before moving on to something new. It
 * lapses unanswered after {@link #WAIT}, or once the player is more than {@link #AWAY} off or either of them is gone.
 * Nothing is brought up while either of them is in a talk ({@link Conversations#busy}).
 * <p>
 * (Andy's story picks, 2026-12-25) One limit for all of them together: a player is remarked to about once every
 * {@link #CALM}, never in the same words twice in a day ({@link #again}), and the truest first ({@link Rank}). So whoever
 * would remark on what they see asks {@link #may}, which is no while that person has something of the player's own to say
 * ({@link StoryRemarks#has}), or their town still owes the player a word for what they did ({@link Deeds#owes}). A warning
 * ({@link Vipers}) isn't a remark: it asks {@link #turn} alone.
 */
public final class Mentions {
	/** An unanswered mention stands this long (ticks); once answered, the beat before a new topic. */
	static final long WAIT = 20L * 20, SWITCH = 20L * 6;
	/** Further off than this, the player has walked away from it. */
	static final double AWAY = 12.0;
	/** The quiet after a remark before anyone makes another to the same player, and how long the same words aren't said again (ticks). */
	static final long CALM = 20L * 60 * 5, SAME_WORDS = 24000L;

	/** What a remark rests on, truest first: what's between you or your story, what their town heard, what they see. */
	enum Rank {
		STORY, TOWN, SIGHT
	}

	/** {@code speaker} said something to {@code player} at {@code at}; answered at {@code answered} (-1: not yet). */
	private record Open(UUID speaker, long at, long answered) {
	}

	/** Player → the mention made to them last. */
	private static final Map<UUID, Open> OPEN = new HashMap<>();

	/** Player → when they were last remarked to; and the lines (lang keys) said to them, and when. */
	private static final Map<UUID, Long> LAST = new HashMap<>();
	private static final Map<UUID, Map<String, Long>> SAID = new HashMap<>();

	private Mentions() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			OPEN.clear();
			LAST.clear();
			SAID.clear();
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID id = handler.player.getUUID();
			OPEN.remove(id);
			LAST.remove(id);
			SAID.remove(id);
		});
	}

	/** Nobody has remarked to {@code player} for {@link #CALM}. */
	static boolean due(ServerPlayer player, long now) {
		Long last = LAST.get(player.getUUID());
		return last == null || now - last >= CALM || now < last;
	}

	/** {@code speaker} may remark on something they see about {@code player} just now ({@link Rank#SIGHT}). */
	public static boolean may(ServerLevel level, Entity speaker, ServerPlayer player) {
		return may(level, speaker, player, Rank.SIGHT);
	}

	/** {@code speaker} may remark to {@code player} just now on something that rests on {@code rank}: it's quiet, the floor is free, and nothing truer waits. */
	static boolean may(ServerLevel level, Entity speaker, ServerPlayer player, Rank rank) {
		return due(player, level.getGameTime()) && turn(level, speaker, player) && (rank == Rank.STORY || !StoryRemarks.has(level, speaker, player))
			&& (rank != Rank.SIGHT || !Deeds.owes(level, player));
	}

	/** {@code words} were said to {@code player} within the day ({@link #SAME_WORDS}), by anyone. */
	public static boolean again(ServerPlayer player, Component words) {
		Long at = words.getContents() instanceof TranslatableContents t ? SAID.getOrDefault(player.getUUID(), Map.of()).get(t.getKey()) : null;
		long now = player.level().getGameTime();
		return at != null && now - at < SAME_WORDS && now >= at;
	}

	/** As {@link #made(ServerLevel, Entity, ServerPlayer)}, in {@code words}: not said to them again today. */
	public static void made(ServerLevel level, Entity speaker, ServerPlayer player, Component words) {
		long now = level.getGameTime();
		if (words.getContents() instanceof TranslatableContents t) {
			Map<String, Long> said = SAID.computeIfAbsent(player.getUUID(), id -> new HashMap<>());
			said.values().removeIf(at -> now - at >= SAME_WORDS);
			said.put(t.getKey(), now);
		}
		LAST.put(player.getUUID(), now);
		made(level, speaker, player);
	}

	/**
	 * The floor is {@code speaker}'s to say something to {@code player} unasked just now: no mention to the player stands
	 * open, and none {@code speaker} made to anyone else.
	 */
	public static boolean turn(ServerLevel level, Entity speaker, ServerPlayer player) {
		if (Conversations.busy(speaker) || Conversations.busy(player)) {
			// (either is in a talk: a remark now would cut across it, and land in its box as if it were the reply)
			return false;
		}
		Open mine = OPEN.get(player.getUUID());
		if (mine != null && standing(level, player, mine)) {
			return false;
		}
		for (Map.Entry<UUID, Open> e : OPEN.entrySet()) {
			Open o = e.getValue();
			if (o.speaker.equals(speaker.getUUID()) && !e.getKey().equals(player.getUUID())) {
				ServerPlayer other = level.getServer().getPlayerList().getPlayer(e.getKey());
				if (other != null && standing(level, other, o)) {
					return false;
				}
			}
		}
		return true;
	}

	/** {@code speaker} brought something up with {@code player}, unasked: it stands open until answered. */
	public static void made(ServerLevel level, Entity speaker, ServerPlayer player) {
		OPEN.put(player.getUUID(), new Open(speaker.getUUID(), level.getGameTime(), -1L));
		// (a remark on them: the stranger's Confront can take it up, IntroTones)
		LastWords.aimed(speaker, player);
	}

	/** {@code player} said something to {@code who}: a mention of theirs that stood open is answered. */
	public static void answered(ServerPlayer player, Entity who) {
		Open o = OPEN.get(player.getUUID());
		if (o != null && o.answered < 0 && o.speaker.equals(who.getUUID())) {
			OPEN.put(player.getUUID(), new Open(o.speaker, o.at, player.level().getGameTime()));
		}
	}

	/** A mention to {@code player} still holds the floor. */
	private static boolean standing(ServerLevel level, ServerPlayer player, Open o) {
		long now = level.getGameTime();
		if (now < o.at) {
			return false;
		}
		Entity speaker = player.level().getEntity(o.speaker);
		long answered = o.answered;
		if (answered < 0 && speaker != null && (Conversations.talking(player, speaker) || speaker instanceof Mob m && Approaches.talking(m))) {
			// (a talk opened with them answers it)
			answered = now;
			OPEN.put(player.getUUID(), new Open(o.speaker, o.at, now));
		}
		if (answered >= 0) {
			return now - answered < SWITCH;
		}
		return now - o.at < WAIT && speaker != null && speaker.isAlive() && player.isAlive() && speaker.distanceTo(player) <= AWAY;
	}
}
