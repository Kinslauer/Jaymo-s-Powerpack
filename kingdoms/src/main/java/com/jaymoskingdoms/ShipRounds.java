package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.monsters.Sightings;
import com.jaymoskingdoms.sailing.Crew;
import com.jaymoskingdoms.sailing.Fleet;
import com.jaymoskingdoms.sailing.Ship;
import com.jaymoskingdoms.sailing.Ships;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Ships on their rounds (Andy, 2026-12-11, on a crewed boat in his clip with no helm that went nowhere: "all fishing ships
 * and otherwise need a way to move the boat, and they should switch locations often and tell you where when you ask
 * instead of the window closing"). His answers on the ship helms and routes page:
 * <ul>
 * <li>Moog's hauling ships and travel ships become the nearest harbour realm's ({@link SeaSites#sailAway}), crewed by
 * its own folk ({@link Corsairs#man}), and sail on their own: a hauling ship as a trader running harbour to harbour
 * ({@link #TRADE}), a travel ship carrying passengers between harbours and the Tideborn isles ({@link #PASSAGE}).</li>
 * <li>Short stops: she lies at each harbour or isle {@link #STOP_LEAST} to {@link #STOP_MOST} ticks (3 to 5 minutes), then
 * on to the next ({@link #next}), home among them now and then.</li>
 * <li>Home, she ties up at her harbour's mooring with her crew aboard; she's only stowed (gone) after lying there
 * {@link #IDLE_STOW} with nobody near ({@link #idle}), to spare the server.</li>
 * <li>"Where are you bound?" ({@link #ANSWER}) on the talk wheel of anyone aboard any crewed ship: the place, which way
 * and how far, and how long till she sails ({@link #bound}); a hand says less and sends you to the skipper; one who
 * speaks a tongue you don't points the way and the name comes through ({@link #gist}).</li>
 * <li>"Buy Passage" on her skipper's Interact page ({@link #offers}): where she's bound next for {@link Ferries#FARE}
 * emeralds' worth, the real voyage, set ashore when she makes it ({@link #setDown}); a fishing smack takes you out to the
 * grounds and home again ({@link Fishers}).</li>
 * </ul>
 * A player can still take the helm of one; that's taking her, as with any realm's ship.
 */
public final class ShipRounds {
	/** "Where are you bound?": an MCA main answer handled by us ({@code McaDialogueMixin}). */
	public static final String ANSWER = "jaymoskingdoms_bound";
	/** {@link Crew#flag}s: a hauling ship trading harbour to harbour; a travel ship carrying passengers, the isles too. */
	static final String TRADE = "rounds_trade", PASSAGE = "rounds_passage";
	/**
	 * (2026-12-11) A raft trader wandering the open sea ({@link TraderRafts}): lying a while at one stretch of water, then off
	 * to another a few hundred blocks away ({@link #WANDER_LEAST} to {@link #WANDER_MOST}), now and then calling at a Tideborn
	 * isle or a realm's harbour ({@link #WANDER_LAND}); hove to while a player is near ({@link #HEAVE}); never stowed.
	 */
	public static final String WANDER = "rounds_wander";
	/** {@link Crew#mode}s: lying at a stop; under way to the next. */
	static final String LYING = "lying", VOYAGE = "voyage";
	/** {@link Crew#boundFor} when she's bound for a Tideborn isle, not a realm's harbour; (a raft trader) for open water. */
	static final int ISLE = -2, OPEN = -3;
	/** A raft trader's next stretch of open water: this far off (blocks). */
	static final double WANDER_LEAST = 200.0, WANDER_MOST = 400.0;
	/** The chance a raft trader's next stop is land (a harbour or an isle within {@link #RANGE}) instead of open water. */
	static final float WANDER_LAND = 0.35F;
	/** A raft trader lies hove to while a player who hasn't paid passage is this near her (blocks). */
	static final double HEAVE = 32.0;
	/** A raft trader who hasn't made her stop in this long (ticks: ten minutes, held up on a shore or hove to) lies where she is. */
	static final long WANDER_VOYAGE = 20L * 60L * 10L;
	/** How long she lies at each stop (ticks: 3 to 5 minutes), and her first stop when she's just put to sea. */
	static final long STOP_LEAST = 20L * 60L * 3L, STOP_MOST = 20L * 60L * 5L, FIRST_STOP = 20L * 60L;
	/** Home with nobody within {@link #SEEN} for this long while ticking (a day), she's stowed. */
	static final long IDLE_STOW = 24000L;
	static final double SEEN = 160.0;
	/** Harbours and isles she calls at lie within this (blocks), at least this far off; she picks among this many nearest. */
	static final double RANGE = 1100.0, LEAST = 64.0;
	static final int CHOICES = 4;
	/** Each time she sails from a stop that isn't home, the chance her next is home. */
	static final float HOME_CHANCE = 0.35F;
	/** Near enough to have made a harbour, and an isle (she can't sail up its beach). */
	static final double HARBOUR_REACH = 18.0, ISLE_REACH = 72.0;
	/** Her sail under way, and nearing her stop. */
	static final double SAIL = 0.7, SAIL_NEAR = 0.35;
	/** What a trader's call earns her realm (emeralds). */
	static final long CALL_PROFIT = 12L;
	/** A hauling ship's crew besides her skipper; a travel ship's. */
	static final int TRADE_HANDS = 3, PASSAGE_HANDS = 2;
	/** Her skipper talks passage from this near. */
	static final double NEAR = 10.0;
	/** A distance is said to the nearest this many blocks. */
	static final int ROUND = 50;
	/** At most this many fingers are held up for the minutes left. */
	static final int FINGERS = 5;

	/** Not saved: when each ship's stop ends (game time); one lying when the server started lies a fresh spell. */
	private static final Map<UUID, Long> UNTIL = new HashMap<>();
	/** Not saved: since when each ship has lain at home with nobody near. */
	private static final Map<UUID, Long> IDLE = new HashMap<>();
	/** Not saved: who has paid passage on each ship. */
	private static final Map<UUID, Set<UUID>> RIDERS = new HashMap<>();
	/** Player → the skipper they're talking passage with. */
	private static final Map<UUID, Integer> ASKED = new HashMap<>();
	/** Not saved: since when each raft trader has been under way to her stop. */
	private static final Map<UUID, Long> SAILED = new HashMap<>();

	private ShipRounds() {
	}

	static void register() {
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> ASKED.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			UNTIL.clear();
			IDLE.clear();
			RIDERS.clear();
			ASKED.clear();
			SAILED.clear();
		});
	}

	/** Whether {@code crew}'s ship is on her rounds. */
	static boolean is(@Nullable Crew crew) {
		return crew != null && (TRADE.equals(crew.flag) || PASSAGE.equals(crew.flag) || WANDER.equals(crew.flag));
	}

	/** Whether {@code crew}'s ship is a raft trader wandering the sea ({@link #WANDER}). */
	static boolean wanders(@Nullable Crew crew) {
		return crew != null && WANDER.equals(crew.flag);
	}

	/** A raft trader just cast off ({@link TraderRafts}): she lies a little where she was, then wanders. */
	static void wander(ServerLevel level, Ship ship, Crew crew) {
		crew.flag = WANDER;
		crew.mode = LYING;
		UNTIL.put(ship.getUUID(), level.getGameTime() + FIRST_STOP);
		Stop first = next(level, ship, crew);
		if (first != null) {
			crew.bound = first.at();
			crew.boundFor = first.realm();
		}
	}

	/** {@code player} no longer has a fare named to them ({@link TraderRafts} named them a price for her instead). */
	static void unask(ServerPlayer player) {
		ASKED.remove(player.getUUID());
	}

	/** She's been sold ({@link TraderRafts}): her rounds and her passengers are over. */
	static void sold(Ship ship) {
		forget(ship);
	}

	/** One of Moog's boats, her helm at {@code helm}, cast off as {@code realm}'s on her rounds ({@code flag}). The ship, or null. */
	static @Nullable Ship castOff(ServerLevel level, Faction realm, BlockPos helm, String flag) {
		Navies.Harbour h = Navies.harbour(level.getServer(), realm.id());
		if (h == null) {
			return null;
		}
		Crew crew = new Crew(Crew.Side.MERCHANT, realm.id(), Pirates.merchantShip(level.getRandom()), h.mooring());
		crew.flag = flag;
		crew.mode = LYING;
		Ship ship = Fleet.castOff(level, helm, crew);
		if (ship != null) {
			Corsairs.man(level, ship, crew, realm, new Corsairs.Complement(Pirates.SEA_CAPTAIN, Folk.GUARD, Folk.GUARD,
				TRADE.equals(flag) ? TRADE_HANDS : PASSAGE_HANDS, 0));
			UNTIL.put(ship.getUUID(), level.getGameTime() + FIRST_STOP);
			Stop first = next(level, ship, crew);
			if (first != null) {
				crew.bound = first.at();
				crew.boundFor = first.realm();
			}
			JaymosKingdoms.LOGGER.info("{} of {} puts to sea on her rounds ({})", crew.name, realm.name(), flag);
		}
		return ship;
	}

	// ---- at the helm --------------------------------------------------------------------------------------------------------

	/** Where she calls next: a harbour's mooring (by its realm) or an isle ({@link #ISLE}). */
	record Stop(BlockPos at, int realm) {
	}

	/**
	 * Her skipper's helm ({@link Corsairs}): {heading, sail}, or null to lie hove to (at a stop, or stowed). She lies her
	 * stop out, then sails for the stop picked when she came in; there she lies again and picks the next.
	 */
	static float @Nullable [] think(ServerLevel level, Ship ship, Crew crew) {
		long now = level.getGameTime();
		boolean wanders = wanders(crew);
		if (wanders && heaveTo(level, ship)) {
			// (a raft trader: a player near who hasn't paid passage, so she lies to for them to come aboard and trade)
			if (VOYAGE.equals(crew.mode)) {
				// (time hove to isn't time lost on her way)
				SAILED.put(ship.getUUID(), now);
			}
			return null;
		}
		if (LYING.equals(crew.mode) || crew.bound == null) {
			crew.mode = LYING;
			long until = UNTIL.computeIfAbsent(ship.getUUID(), k -> now + stop(level.getRandom()));
			if (!wanders && idle(level, ship, crew, now)) {
				return null;
			}
			if (now < until) {
				return null;
			}
			if (crew.bound == null) {
				Stop next = next(level, ship, crew);
				if (next == null) {
					UNTIL.put(ship.getUUID(), now + stop(level.getRandom()));
					return null;
				}
				crew.bound = next.at();
				crew.boundFor = next.realm();
			}
			UNTIL.remove(ship.getUUID());
			IDLE.remove(ship.getUUID());
			SAILED.put(ship.getUUID(), now);
			crew.mode = VOYAGE;
		}
		double d = Math.sqrt(Raids.horizontal(ship.blockPosition(), crew.bound));
		long since = SAILED.computeIfAbsent(ship.getUUID(), k -> now);
		if (d < (crew.boundFor == ISLE ? ISLE_REACH : HARBOUR_REACH) || wanders && now - since > WANDER_VOYAGE) {
			// (a raft trader held up on her way, run onto a shore or hove to long: she lies where she is, and picks again)
			arrive(level, ship, crew);
			return null;
		}
		crew.mode = VOYAGE;
		crew.goal = crew.bound;
		return new float[] {Fleet.bearing(ship, crew.bound.getX() + 0.5, crew.bound.getZ() + 0.5), (float)(d < 40.0 ? SAIL_NEAR : SAIL)};
	}

	/** She's made her stop: passengers set ashore, a trader's call paid, and she lies there a while, her next stop picked. */
	private static void arrive(ServerLevel level, Ship ship, Crew crew) {
		BlockPos here = crew.bound;
		int hereFor = crew.boundFor;
		setDown(level, ship, crew, here, hereFor);
		if (TRADE.equals(crew.flag)) {
			Factions.update(level.getServer(), crew.faction, x -> x.withTreasury(x.treasury() + CALL_PROFIT));
		}
		crew.mode = LYING;
		SAILED.remove(ship.getUUID());
		UNTIL.put(ship.getUUID(), level.getGameTime() + stop(level.getRandom()));
		Stop next = next(level, ship, crew);
		crew.bound = next == null ? null : next.at();
		crew.boundFor = next == null ? -1 : next.realm();
		JaymosKingdoms.LOGGER.info("{} lies at {} a while, then {}", crew.name, here.toShortString(), next == null ? "nowhere yet" : next.at().toShortString());
	}

	/** How long a stop lasts (ticks). */
	static long stop(RandomSource random) {
		return STOP_LEAST + (long)random.nextInt((int)(STOP_MOST - STOP_LEAST + 1));
	}

	/**
	 * Lying at home with nobody near for {@link #IDLE_STOW}: she's stowed (gone), and true. A player near starts the count
	 * again.
	 */
	private static boolean idle(ServerLevel level, Ship ship, Crew crew, long now) {
		if (Raids.horizontal(ship.blockPosition(), crew.home) > HARBOUR_REACH * HARBOUR_REACH * 4 || Raids.playerNear(level, ship.blockPosition(), SEEN)) {
			IDLE.remove(ship.getUUID());
			return false;
		}
		long since = IDLE.computeIfAbsent(ship.getUUID(), k -> now);
		if (now - since < IDLE_STOW) {
			return false;
		}
		forget(ship);
		JaymosKingdoms.LOGGER.info("{} lay long at home with nobody near: stowed", crew.name);
		Navies.stow(ship);
		return true;
	}

	/** She's gone (stowed, sunk): what's kept of her here is let go. */
	static void forget(Ship ship) {
		UNTIL.remove(ship.getUUID());
		IDLE.remove(ship.getUUID());
		RIDERS.remove(ship.getUUID());
		SAILED.remove(ship.getUUID());
	}

	/** Whether a player is within {@link #HEAVE} of her who isn't riding with her on a paid passage. */
	private static boolean heaveTo(ServerLevel level, Ship ship) {
		Set<UUID> riders = RIDERS.getOrDefault(ship.getUUID(), Set.of());
		for (ServerPlayer p : level.players()) {
			if (!p.isSpectator() && p.distanceToSqr(ship) < HEAVE * HEAVE && !riders.contains(p.getUUID())) {
				return true;
			}
		}
		return false;
	}

	/**
	 * A raft trader's next stop ({@link #WANDER}): now and then ({@link #WANDER_LAND}) the nearest of a few harbours and
	 * Tideborn isles within {@link #RANGE}, else a stretch of open water {@link #WANDER_LEAST} to {@link #WANDER_MOST} off,
	 * the sea's own (an ocean) where one is found that way.
	 */
	private static @Nullable Stop wanderNext(ServerLevel level, Ship ship) {
		MinecraftServer server = level.getServer();
		RandomSource random = level.getRandom();
		BlockPos at = ship.blockPosition();
		if (random.nextFloat() < WANDER_LAND) {
			List<Stop> stops = new ArrayList<>();
			for (Faction other : Factions.all(server)) {
				if (other.fallen() || !other.type().isRealm() && !Isles.port(server, other)) {
					continue;
				}
				Navies.Harbour h = Navies.harbour(server, other.id());
				if (h == null) {
					continue;
				}
				double d = Raids.horizontal(h.mooring(), at);
				if (d >= LEAST * LEAST && d <= RANGE * RANGE) {
					stops.add(new Stop(h.mooring(), other.id()));
				}
			}
			stops.sort(Comparator.comparingDouble(s -> Raids.horizontal(s.at(), at)));
			List<Stop> picks = new ArrayList<>(stops.subList(0, Math.min(CHOICES, stops.size())));
			Ferries.Isle isle = Ferries.nearestIsle(level, at);
			if (isle != null) {
				double d = Raids.horizontal(isle.at(), at);
				if (d >= ISLE_REACH * ISLE_REACH && d <= RANGE * RANGE) {
					picks.add(new Stop(new BlockPos(isle.at().getX(), Stacked.seaLevel(level) - 1, isle.at().getZ()), ISLE));
				}
			}
			if (!picks.isEmpty()) {
				return picks.get(random.nextInt(picks.size()));
			}
		}
		BlockPos any = null;
		for (int tries = 0; tries < 8; tries++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			double d = WANDER_LEAST + random.nextDouble() * (WANDER_MOST - WANDER_LEAST);
			BlockPos to = new BlockPos(at.getX() + Mth.floor(Math.cos(angle) * d), Stacked.seaLevel(level) - 1, at.getZ() + Mth.floor(Math.sin(angle) * d));
			if (level.getBiome(to).is(net.minecraft.tags.BiomeTags.IS_OCEAN)) {
				return new Stop(to, OPEN);
			}
			if (any == null) {
				any = to;
			}
		}
		return any == null ? null : new Stop(any, OPEN);
	}

	/**
	 * Where she calls next, from where she lies: one of the {@link #CHOICES} nearest harbours of realms (and raft towns)
	 * within {@link #RANGE} not at war with hers, a travel ship's nearest Tideborn isle among them, or home now and then.
	 * Never where she lies now. Null if there's nowhere to go (she lies on).
	 */
	static @Nullable Stop next(ServerLevel level, Ship ship, Crew crew) {
		if (wanders(crew)) {
			return wanderNext(level, ship);
		}
		MinecraftServer server = level.getServer();
		RandomSource random = level.getRandom();
		BlockPos at = ship.blockPosition();
		Faction mine = Factions.get(server, crew.faction);
		boolean atHome = Raids.horizontal(at, crew.home) < HARBOUR_REACH * HARBOUR_REACH * 4;
		Stop home = new Stop(crew.home, crew.faction);
		if (!atHome && random.nextFloat() < HOME_CHANCE) {
			return home;
		}
		List<Stop> stops = new ArrayList<>();
		for (Faction other : Factions.all(server)) {
			if (other.id() == crew.faction || other.fallen() || !other.type().isRealm() && !Isles.port(server, other)
				|| mine != null && Relations.atWar(mine, other)) {
				continue;
			}
			Navies.Harbour h = Navies.harbour(server, other.id());
			if (h == null) {
				continue;
			}
			double d = Raids.horizontal(h.mooring(), at);
			if (d >= LEAST * LEAST && d <= RANGE * RANGE) {
				stops.add(new Stop(h.mooring(), other.id()));
			}
		}
		stops.sort(Comparator.comparingDouble(s -> Raids.horizontal(s.at(), at)));
		List<Stop> picks = new ArrayList<>(stops.subList(0, Math.min(CHOICES, stops.size())));
		if (PASSAGE.equals(crew.flag)) {
			Ferries.Isle isle = Ferries.nearestIsle(level, at);
			if (isle != null) {
				double d = Raids.horizontal(isle.at(), at);
				if (d >= ISLE_REACH * ISLE_REACH && d <= RANGE * RANGE) {
					picks.add(new Stop(new BlockPos(isle.at().getX(), Stacked.seaLevel(level) - 1, isle.at().getZ()), ISLE));
				}
			}
		}
		if (!atHome) {
			picks.add(home);
		}
		return picks.isEmpty() ? null : picks.get(random.nextInt(picks.size()));
	}

	// ---- where she's bound ------------------------------------------------------------------------------------------------

	/** Whether "Where are you bound?" shows on {@code v}'s wheel: one of a ship's company aboard her, or a boat's folk of Moog's. */
	public static boolean canAsk(@Nullable Entity v) {
		return v instanceof LivingEntity mob && !mob.isBaby() && (mob.getVehicle() instanceof Ship ship && ship.crew != null
			|| mob instanceof Worker w && SeaSites.isRole(w.role()));
	}

	/**
	 * {@code player} asked {@code speaker} where she's bound: their answer said through {@code say} (on the talk screen),
	 * and what they mean in plain words to one who doesn't speak their tongue ({@link #gist}).
	 */
	public static void answer(ServerPlayer player, LivingEntity speaker, java.util.function.Consumer<Component> say) {
		if (!(speaker.level() instanceof ServerLevel level)) {
			return;
		}
		Bound b = bound(level, speaker);
		say.accept(b.words());
		if (!Languages.understands(player, speaker)) {
			player.sendSystemMessage(gist(level, speaker, b).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
		}
	}

	/** What they say, and for the gist: where she's bound (null: nowhere they'd name), and minutes till she sails (0: under way). */
	record Bound(Component words, @Nullable BlockPos to, @Nullable Component place, long minutes) {
	}

	/** Where {@code speaker}'s ship is bound, in their words. */
	static Bound bound(ServerLevel level, LivingEntity speaker) {
		if (!(speaker.getVehicle() instanceof Ship ship) || ship.crew == null) {
			// one of a boat's folk of Moog's, lying where the mod floated her: nowhere to go till a realm's harbour is in reach
			return new Bound(Component.translatable("talk.jaymoskingdoms.bound.nowhere"), null, null, 0);
		}
		Crew crew = ship.crew;
		boolean captain = speaker.getUUID().equals(crew.captain);
		BlockPos from = speaker.blockPosition();
		long now = level.getGameTime();
		if (crew.side == Crew.Side.PIRATE) {
			return new Bound(Component.translatable(captain ? "talk.jaymoskingdoms.bound.pirate" : "talk.jaymoskingdoms.bound.pirate.hand"), null, null, 0);
		}
		if (crew.side == Crew.Side.NAVY) {
			Faction f = Factions.get(level.getServer(), crew.faction);
			return new Bound(Component.translatable(captain ? "talk.jaymoskingdoms.bound.navy" : "talk.jaymoskingdoms.bound.ask_skipper", realmName(f)), null,
				null, 0);
		}
		if (crew.side == Crew.Side.WHALER) {
			Faction f = Factions.get(level.getServer(), crew.faction);
			return new Bound(Component.translatable(captain ? "talk.jaymoskingdoms.bound.whaler" : "talk.jaymoskingdoms.bound.ask_skipper", realmName(f)), null,
				null, 0);
		}
		if (BlossomTraders.is(crew)) {
			return new Bound(Component.translatable("talk.jaymoskingdoms.bound.blossom"), null, null, 0);
		}
		if (crew.side == Crew.Side.FISHER) {
			return fisher(level, ship, crew, captain, from);
		}
		// a merchantman, a boatman's smack, a ship on her rounds: where she's bound by name
		if (crew.bound == null) {
			return new Bound(Component.translatable("talk.jaymoskingdoms.bound.undecided"), null, null, 0);
		}
		Component place = placeName(level, crew.bound, crew.boundFor);
		Component way = Sightings.direction(from, crew.bound);
		int blocks = blocks(from, crew.bound);
		if (!captain) {
			return new Bound(Component.translatable("talk.jaymoskingdoms.bound.hand", place, way), crew.bound, place, 0);
		}
		Long until = UNTIL.get(ship.getUUID());
		if (is(crew) && LYING.equals(crew.mode) && until != null && until > now) {
			long minutes = minutes(until - now);
			return new Bound(Component.translatable("talk.jaymoskingdoms.bound.lying", minutes, place, way, blocks), crew.bound, place, minutes);
		}
		return new Bound(Component.translatable(is(crew) && PASSAGE.equals(crew.flag) ? "talk.jaymoskingdoms.bound.under_way.passage"
			: "talk.jaymoskingdoms.bound.under_way", place, way, blocks), crew.bound, place, 0);
	}

	/** A fishing smack's skipper (or hand): out to the grounds, on them, home with the catch, or lying in port. */
	private static Bound fisher(ServerLevel level, Ship ship, Crew crew, boolean captain, BlockPos from) {
		Faction f = Factions.get(level.getServer(), crew.faction);
		Component home = realmName(f);
		Component grounds = Component.translatable("place.jaymoskingdoms.bound.grounds");
		long left = Fishers.minutesLeft(level, ship);
		String mode = crew.mode == null ? "" : crew.mode;
		BlockPos to = crew.bound;
		switch (mode) {
			case "fishing" -> {
				Component then = Component.translatable(Fishers.moreGrounds(ship) ? "talk.jaymoskingdoms.bound.fisher.then_grounds"
					: "talk.jaymoskingdoms.bound.fisher.then_home", home);
				return new Bound(Component.translatable(captain ? "talk.jaymoskingdoms.bound.fisher.fishing" : "talk.jaymoskingdoms.bound.fisher.fishing.hand", left,
					then), to, grounds, left);
			}
			case Fishers.MOORED -> {
				return new Bound(Component.translatable(captain ? "talk.jaymoskingdoms.bound.fisher.moored" : "talk.jaymoskingdoms.bound.fisher.moored.hand", left),
					null, grounds, left);
			}
			case "homeward" -> {
				if (to == null) {
					return new Bound(Component.translatable("talk.jaymoskingdoms.bound.fisher.homeward", home, Component.literal("?"), 0), null, home, 0);
				}
				return new Bound(Component.translatable(captain ? "talk.jaymoskingdoms.bound.fisher.homeward" : "talk.jaymoskingdoms.bound.hand", home,
					Sightings.direction(from, to), blocks(from, to)), to, home, 0);
			}
			default -> {
				if (to == null) {
					return new Bound(Component.translatable("talk.jaymoskingdoms.bound.undecided"), null, null, 0);
				}
				return new Bound(Component.translatable(captain ? "talk.jaymoskingdoms.bound.fisher.outward" : "talk.jaymoskingdoms.bound.hand", grounds,
					Sightings.direction(from, to), blocks(from, to)), to, grounds, 0);
			}
		}
	}

	/** What they mean, from their hands, to one who doesn't speak their tongue: which way, the name, and how many minutes. */
	static MutableComponent gist(ServerLevel level, LivingEntity speaker, Bound b) {
		if (b.to() == null || b.place() == null) {
			return b.minutes() > 0 ? Component.translatable("talk.jaymoskingdoms.bound.gist.wait", Math.min(FINGERS, b.minutes()))
				: Component.translatable("talk.jaymoskingdoms.bound.gist.none");
		}
		Component way = Sightings.direction(speaker.blockPosition(), b.to());
		return b.minutes() > 0 ? Component.translatable("talk.jaymoskingdoms.bound.gist.later", way, b.place(), Math.min(FINGERS, b.minutes()))
			: Component.translatable("talk.jaymoskingdoms.bound.gist", way, b.place());
	}

	/** A stop's name: its realm's (a harbour), the isle village's, or "an isle" if it has none yet. */
	static Component placeName(ServerLevel level, BlockPos at, int realm) {
		if (realm == OPEN) {
			return Component.translatable("place.jaymoskingdoms.bound.open_sea");
		}
		if (realm == ISLE) {
			Ferries.Isle isle = Ferries.nearestIsle(level, at);
			return isle != null && isle.name() != null ? Component.literal(isle.name()) : Component.translatable("place.jaymoskingdoms.ferry.isle");
		}
		return realmName(realm < 0 ? null : Factions.get(level.getServer(), realm));
	}

	private static Component realmName(@Nullable Faction f) {
		return f == null ? Component.translatable("talk.jaymoskingdoms.ship.home_port") : Component.literal(f.name());
	}

	private static int blocks(BlockPos from, BlockPos to) {
		return Math.max(ROUND, Math.round((float)Math.sqrt(Raids.horizontal(from, to)) / ROUND) * ROUND);
	}

	/** Ticks as whole minutes, at least one. */
	static long minutes(long ticks) {
		return Math.max(1L, (ticks + ShipTalk.MINUTE - 1) / ShipTalk.MINUTE);
	}

	// ---- passage ------------------------------------------------------------------------------------------------------------

	/**
	 * "Buy Passage" shows on {@code v}'s Interact page: the skipper of a ship on her rounds bound somewhere, or of a realm's
	 * fishing smack, near enough, and the player not already riding with her.
	 */
	static boolean offers(ServerPlayer player, LivingEntity v) {
		if (!(v.getVehicle() instanceof Ship ship) || ship.crew == null || !v.getUUID().equals(ship.crew.captain) || ship.foundering()
			|| v.distanceTo(player) > NEAR) {
			return false;
		}
		Crew crew = ship.crew;
		// (a raft trader takes passengers only while she's bound for land: open water is nowhere to be set down)
		boolean goes = is(crew) && crew.bound != null && !(wanders(crew) && crew.boundFor == OPEN) || crew.side == Crew.Side.FISHER;
		return goes && !RIDERS.getOrDefault(ship.getUUID(), Set.of()).contains(player.getUUID());
	}

	/** {@code player} pressed "Buy Passage": where she's bound, and the fare. */
	static void talk(ServerPlayer player, LivingEntity v) {
		if (!offers(player, v) || !(v.getVehicle() instanceof Ship ship)) {
			return;
		}
		ServerLevel level = player.level();
		Crew crew = ship.crew;
		TraderRafts.unask(player);
		Component words = crew.side == Crew.Side.FISHER
			? Component.translatable("talk.jaymoskingdoms.bound.passage.fisher", Ferries.FARE)
			: Component.translatable("talk.jaymoskingdoms.bound.passage", placeName(level, crew.bound, crew.boundFor), Ferries.FARE);
		if (!ServerPlayNetworking.canSend(player, TalkNet.Ask.TYPE)) {
			Speech.tell(level, v, player, words, Speech.WHITE);
			return;
		}
		ASKED.put(player.getUUID(), v.getId());
		ServerPlayNetworking.send(player, new TalkNet.Ask(v.getId(), Introductions.called(player, v), words,
			List.of(Component.translatable("talk.jaymoskingdoms.ferry.option.pay", Ferries.FARE), Component.translatable("talk.jaymoskingdoms.work.close")),
			List.of(player.isCreative() || Money.canPay(player, Money.worth(Ferries.FARE)), true)));
	}

	/** An answer to a skipper's fare; false when it wasn't one. */
	static boolean answer(ServerPlayer player, TalkNet.Answer answer) {
		Integer asked = ASKED.get(player.getUUID());
		if (asked == null || asked != answer.entityId()) {
			return false;
		}
		ASKED.remove(player.getUUID());
		ServerLevel level = player.level();
		if (answer.option() != 0 || !(level.getEntity(answer.entityId()) instanceof LivingEntity v) || !offers(player, v)
			|| !(v.getVehicle() instanceof Ship ship)) {
			return true;
		}
		if (!player.isCreative() && !Money.charge(player, Money.worth(Ferries.FARE))) {
			return true;
		}
		RIDERS.computeIfAbsent(ship.getUUID(), k -> new HashSet<>()).add(player.getUUID());
		if (Ships.aboard(player) != ship) {
			board(level, player, ship);
		}
		Introductions.learn(player, v);
		Speech.tell(level, v, player, Component.translatable(ship.crew.side == Crew.Side.FISHER ? "talk.jaymoskingdoms.bound.paid.fisher"
			: "talk.jaymoskingdoms.bound.paid"), Speech.WHITE);
		return true;
	}

	/** {@code player} taken out to {@code ship} and set on her deck, on a free spot of it. */
	private static void board(ServerLevel level, ServerPlayer player, Ship ship) {
		List<Vec3> deck = new ArrayList<>(Fleet.stations(ship).deck());
		Vec3 at = ship.helmStand();
		if (!deck.isEmpty()) {
			Vec3 spot = deck.get(level.getRandom().nextInt(deck.size()));
			at = ship.toWorld(spot.x, spot.y, spot.z);
		}
		player.teleportTo(level, at.x, at.y + 0.05, at.z, Set.of(), ship.getYRot(), player.getXRot(), false);
	}

	/**
	 * She's made {@code here} (a harbour by its realm, or an isle): everyone who paid passage and is still aboard is set
	 * ashore there. One who left her on the way is let go. Where there's no ground made yet to stand on, they stay aboard.
	 */
	static void setDown(ServerLevel level, Ship ship, Crew crew, BlockPos here, int hereFor) {
		Set<UUID> riders = RIDERS.get(ship.getUUID());
		if (riders == null || riders.isEmpty()) {
			return;
		}
		BlockPos land;
		if (hereFor == ISLE) {
			land = Journeys.ground(level, here);
		} else {
			Navies.Harbour h = hereFor >= 0 ? Navies.harbour(level.getServer(), hereFor) : null;
			land = h != null ? h.shore() : null;
		}
		if (land == null) {
			return;
		}
		BlockPos at = Construction.standable(level, land, 8);
		LivingEntity skipper = crew.captain == null ? null : level.getEntity(crew.captain) instanceof LivingEntity c ? c : null;
		for (UUID id : List.copyOf(riders)) {
			ServerPlayer p = level.getServer().getPlayerList().getPlayer(id);
			riders.remove(id);
			if (p == null || Ships.aboard(p) != ship) {
				continue;
			}
			if (skipper != null) {
				Speech.tell(level, skipper, p, Component.translatable("talk.jaymoskingdoms.bound.landed", placeName(level, here, hereFor)), Speech.WHITE);
			}
			p.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, Set.of(), p.getYRot(), p.getXRot(), false);
		}
		if (riders.isEmpty()) {
			RIDERS.remove(ship.getUUID());
		}
	}
}
