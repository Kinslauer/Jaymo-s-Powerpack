package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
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
 */
public final class Mentions {
	/** An unanswered mention stands this long (ticks); once answered, the beat before a new topic. */
	static final long WAIT = 20L * 20, SWITCH = 20L * 6;
	/** Further off than this, the player has walked away from it. */
	static final double AWAY = 12.0;

	/** {@code speaker} said something to {@code player} at {@code at}; answered at {@code answered} (-1: not yet). */
	private record Open(UUID speaker, long at, long answered) {
	}

	/** Player → the mention made to them last. */
	private static final Map<UUID, Open> OPEN = new HashMap<>();

	private Mentions() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> OPEN.clear());
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> OPEN.remove(handler.player.getUUID()));
	}

	/**
	 * {@code speaker} may bring something up with {@code player} unasked just now: no mention to the player stands open, and
	 * none {@code speaker} made to anyone else.
	 */
	public static boolean may(ServerLevel level, Entity speaker, ServerPlayer player) {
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
