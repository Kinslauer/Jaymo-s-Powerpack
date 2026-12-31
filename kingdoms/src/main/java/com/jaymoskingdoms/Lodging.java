package com.jaymoskingdoms;

import com.jaymoskingdoms.world.hunters.HunterDread;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-07): "I should be able to ask if there are any free rooms or if i can spend the night."
 * <p>
 * A hail ({@link Hails.Act#ASK_ROOM}) to any grown townsperson. What they say:
 * <ul>
 * <li>a keeper of beds (a wayside inn's keeper, {@link WaysideInns#TAG}; a trade city's innkeeper; anyone at work in a
 * tavern) has room: the beds are there for travellers (the Hearthkeeper's custom), and you have their leave for the night.
 * One who fears you says there's none ({@link HunterDread#noRoom}).</li>
 * <li>a friend ({@link #HOST_HEARTS}) with a home puts you up: their leave for the night ({@link #welcome}) means no
 * trespass in their house ({@link Trespass}) and their door's night lock opens to you ({@link #opens}, {@link Locks}).</li>
 * <li>someone who can't stand you won't have it; anyone else sends you to the tavern, or an inn on the road.</li>
 * </ul>
 * Leave lasts until the next morning ({@link #MORNING}), and covers one companion: a player you share a bed with
 * ({@link SharedBeds#companion}) standing by you when you ask.
 */
final class Lodging {
	/** MCA hearts with someone at which they'd have you under their roof. */
	static final int HOST_HEARTS = 25;
	/** Leave runs out at this time of the next day (ticks after sunrise). */
	static final long MORNING = 3000L;
	/** Lines for each answer. */
	static final int LINES = 3;
	/** How near (blocks) your spouse or partner must be to be given the room with you. */
	static final double COMPANION = 8.0;

	/** Someone's leave for a player to sleep under their roof: whose, the home it's for, its door's lock, the day it was given. */
	private record Leave(UUID host, @Nullable GlobalPos home, long doorKey, long day) {
	}

	/** Player → the leave they have. */
	private static final Map<UUID, Leave> LEAVE = new HashMap<>();

	private Lodging() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> LEAVE.clear());
	}

	/** {@code player} can ask {@code mob} for a bed: a grown townsperson, not already their host tonight. */
	static boolean offered(ServerPlayer player, Mob mob) {
		if (!(mob instanceof Villager v) || v.isBaby() || !v.isAlive()) {
			return false;
		}
		Leave l = valid(player);
		return l == null || !l.host.equals(v.getUUID());
	}

	/** {@code player} asked {@code mob} for a room, or a bed for the night. */
	static void ask(ServerLevel level, ServerPlayer player, Mob mob) {
		if (!(mob instanceof Villager v)) {
			return;
		}
		if (keepsBeds(level, v)) {
			// (one afraid of a known hunter says there's no room, though there is: HunterDread)
			if (HunterDread.noRoom(level, player, v)) {
				return;
			}
			give(level, player, v);
			say(level, player, v, "inn");
			return;
		}
		if (Recollections.rememberer(v) && Recollections.refuses(v, player)) {
			say(level, player, v, "cold");
			return;
		}
		if (McaCompat.home(v).isPresent() && McaCompat.isMca(v) && (McaCompat.heartsOf(v, player) >= HOST_HEARTS || WoreTheRope.kin(v, player))) {
			give(level, player, v);
			say(level, player, v, "host");
			return;
		}
		say(level, player, v, Remedies.tavernAt(level, player.position()) ? "here" : "elsewhere");
	}

	/** {@code v} keeps beds for travellers: an inn's keeper, or someone at work in a tavern. */
	static boolean keepsBeds(ServerLevel level, Villager v) {
		return v.entityTags().contains(WaysideInns.TAG) || v.entityTags().contains(TradeCities.ROLE_TAG + "innkeeper") || Remedies.inTavern(level, v);
	}

	/** {@code player} is a guest of {@code v}'s house tonight: their host, or one who shares the host's home. */
	static boolean welcome(ServerPlayer player, Villager v) {
		Leave l = valid(player);
		if (l == null) {
			return false;
		}
		if (l.host.equals(v.getUUID())) {
			return true;
		}
		GlobalPos home = McaCompat.home(v).orElse(null);
		return home != null && home.equals(l.home);
	}

	/** {@code player}'s host tonight lives behind the lock that answers {@code key}. */
	static boolean opens(ServerPlayer player, long key) {
		Leave l = valid(player);
		return l != null && key != 0L && l.doorKey == key;
	}

	/** {@code player} has paid {@code v} for a bed: theirs till morning. */
	static void guest(ServerLevel level, ServerPlayer player, Villager v) {
		give(level, player, v);
	}

	private static void give(ServerLevel level, ServerPlayer player, Villager v) {
		GlobalPos home = McaCompat.home(v).orElse(null);
		BlockPos door = NightLocks.homeDoor(level, v);
		Leave leave = new Leave(v.getUUID(), home, door == null ? 0L : NightLocks.houseKey(door), Deeds.today(level.getServer()));
		LEAVE.put(player.getUUID(), leave);
		// (Andy's pick: a room for two) the one you share a bed with, by you now, has the same leave; a villager (a spouse, a
		// hired hand) needs none to come in with you
		ServerPlayer companion = SharedBeds.companion(player, COMPANION);
		if (companion != null) {
			LEAVE.put(companion.getUUID(), leave);
		}
	}

	/** The leave {@code player} has, if it hasn't run out (the morning after it was given). */
	private static @Nullable Leave valid(ServerPlayer player) {
		Leave l = LEAVE.get(player.getUUID());
		if (l == null) {
			return null;
		}
		ServerLevel level = player.level();
		long today = Deeds.today(level.getServer());
		if (today > l.day + 1 || today == l.day + 1 && Royals.timeOfDay(Factions.level(level.getServer())) >= MORNING) {
			LEAVE.remove(player.getUUID());
			return null;
		}
		return l;
	}

	private static void say(ServerLevel level, ServerPlayer player, Villager v, String answer) {
		Speech.sayTo(level, v, player, Component.translatable("lodging.jaymoskingdoms." + answer + "." + level.getRandom().nextInt(LINES)),
			answer.equals("cold") ? Speech.YELLOW : Speech.WHITE);
	}
}
