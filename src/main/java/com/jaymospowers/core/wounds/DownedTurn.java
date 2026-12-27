package com.jaymospowers.core.wounds;

import com.jaymospowers.core.Carry;
import com.jaymospowers.core.Crawl;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;

/**
 * Andy (2026-12-01): "downed players and mobs should be able to randomly fall face down or up, and a tap of shift should
 * roll them over like prone, except with a slower, wounded animation". A player going down from their feet lands on their
 * back ({@code Crawl.SUPINE}) or face down, by chance ({@link #FACE_UP_CHANCE}); one already flat stays as they lay. A
 * tap of sneak (let go within {@link #TAP_TICKS}) rolls them over, belly to back or back to belly; the client draws it
 * slowly, with a stall on the side ({@code CrawlPose}, {@link #TURN_TICKS}). A longer hold is still the getting up or the
 * giving up ({@link Downed}), counted from past the tap. (Downed mobs: {@code DownedLie}, {@code DownedPose}.)
 */
public final class DownedTurn {
	/** The chance a player going down from their feet lands on their back. */
	public static final float FACE_UP_CHANCE = 0.5F;
	/** Sneak let go within this many ticks of pressing it is a tap: a roll over, not the start of a hold. */
	public static final int TAP_TICKS = 5;
	/** A downed roll over takes this long (ticks; the prone one by choice takes 10): none starts again until it's done. */
	public static final int TURN_TICKS = 40;

	/** A downed player → how long they've held sneak (ticks), this press. */
	private static final Map<UUID, Integer> SNEAK = new HashMap<>();
	/** A downed player → when their last roll over began (game time). */
	private static final Map<UUID, Long> LAST = new HashMap<>();

	private DownedTurn() {
	}

	/** {@code player} has just gone down: on their back or face down, by chance, unless they were already lying flat. */
	static void fell(ServerLevel level, ServerPlayer player) {
		SNEAK.remove(player.getUUID());
		LAST.remove(player.getUUID());
		DownKick.ready(player);
		if (player.hasAttached(Crawl.CRAWLING)) {
			// already flat (prone, crawling, felled): they stay as they lay
			return;
		}
		if (level.getRandom().nextFloat() < FACE_UP_CHANCE) {
			player.setAttached(Crawl.SUPINE, true);
		} else {
			player.removeAttached(Crawl.SUPINE);
		}
	}

	/**
	 * A downed player's sneak this tick: true while it's held past a tap (the getting up or the giving up count it), and a
	 * tap let go rolls them over when {@code canTurn}.
	 */
	static boolean held(ServerLevel level, ServerPlayer player, long now, boolean canTurn) {
		UUID id = player.getUUID();
		if (player.isShiftKeyDown()) {
			return SNEAK.merge(id, 1, Integer::sum) > TAP_TICKS;
		}
		Integer pressed = SNEAK.remove(id);
		if (pressed != null && pressed <= TAP_TICKS && canTurn) {
			Long last = LAST.get(id);
			if (last == null || now - last >= TURN_TICKS) {
				turn(level, player, now);
			}
		}
		return false;
	}

	/** Over onto the back, or back onto the belly: a groan with the effort, and the rustle of turning. */
	private static void turn(ServerLevel level, ServerPlayer player, long now) {
		LAST.put(player.getUUID(), now);
		if (Crawl.supine(player)) {
			player.removeAttached(Crawl.SUPINE);
		} else {
			player.setAttached(Crawl.SUPINE, true);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_HURT, SoundSource.PLAYERS, 0.35F,
			0.55F + level.getRandom().nextFloat() * 0.1F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.5F, 0.6F);
	}

	/**
	 * Whether a downed player is free to roll over just now: awake, lying loose on the ground (not carried or dragged, not
	 * sat against a wall, not in the water), not getting up and not pinned under an executioner's blow.
	 */
	static boolean canTurn(ServerPlayer player, boolean out) {
		return !out && !Carry.isCarried(player) && Crawl.canCrawl(player) && player.hasAttached(Crawl.CRAWLING) && !player.hasAttached(Downed.RISING)
			&& !player.hasAttached(DownedLie.PROPPED)
			&& !MobExecutions.pinned(player) && !com.jaymospowers.core.finisher.ExecutionLock.locked(player);
	}

	/**
	 * Whether a downed player holding sneak to get up can start the push up: not lying on their back (rolled over onto the
	 * belly first, which this starts) and not part way through a roll over. Sat against a wall, always.
	 */
	static boolean readyToRise(ServerLevel level, ServerPlayer player, long now) {
		if (player.hasAttached(DownedLie.PROPPED)) {
			// sat against a wall: up it, however they lay
			return true;
		}
		Long last = LAST.get(player.getUUID());
		boolean turning = last != null && now - last < TURN_TICKS;
		if (Crawl.supine(player) && !turning) {
			turn(level, player, now);
			return false;
		}
		return !turning;
	}

	/**
	 * Andy (2026-12-01: "add an option to the window for rolling the body, so you can identify people on a battlefield")
	 * Whether someone else can roll this downed player over from the body menu ({@code DownedLie#offersRoll}): out cold or
	 * not, lying loose on the ground and not part way through a roll.
	 */
	static boolean canBeTurned(ServerPlayer player) {
		Long last = LAST.get(player.getUUID());
		return player.hasAttached(Crawl.CRAWLING) && Crawl.canCrawl(player) && !player.hasAttached(Downed.RISING)
			&& (last == null || player.level().getGameTime() - last >= TURN_TICKS);
	}

	/** Rolled over by someone else (the body menu): the same turn as their own tap. */
	static void turnedBy(ServerLevel level, ServerPlayer player) {
		turn(level, player, level.getGameTime());
	}

	/** A held sneak forgotten (knocked out, in a coma: those presses are theirs), so letting go isn't taken for a tap. */
	static void reset(Player player) {
		SNEAK.remove(player.getUUID());
	}

	/** No longer down: nothing kept. */
	static void forget(Player player) {
		SNEAK.remove(player.getUUID());
		LAST.remove(player.getUUID());
	}
}
