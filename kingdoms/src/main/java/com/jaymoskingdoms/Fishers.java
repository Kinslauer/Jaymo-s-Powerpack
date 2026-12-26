package com.jaymoskingdoms;

import com.jaymoskingdoms.sailing.Crew;
import com.jaymoskingdoms.sailing.Fleet;
import com.jaymoskingdoms.sailing.Ship;
import com.jaymoskingdoms.seas.Offshore;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.Nullable;

/**
 * Fishing smacks (Andy's ocean pick-list, "More ships, and ships that sail themselves": a fishing boat). A realm with a
 * harbour ({@link Navies}) sends out a smack now and then, crewed by its fishermen: out to a fishing ground well off the
 * coast (where the fish are now, {@code SeaLife}), a few minutes hove to there with her lines over the side (the splash
 * of the lines, a fish now and then), then home, where her catch goes into the realm's stores. Pirates take her if they
 * can; she runs from them as a merchantman does. A player can hail her as they hail a merchantman ({@link SeaTrade}) and
 * buy from her catch.
 * <p>
 * Andy (2026-12-11), on his ship helms and routes page: ships "should switch locations often". A smack works two or
 * three grounds a trip, {@link ShipRounds#STOP_LEAST} to {@link ShipRounds#STOP_MOST} on each ({@link #nextGround}), then
 * sails home, lands her catch and ties up at the mooring with her crew aboard ({@link #MOORED}) for another such spell
 * before she puts out again. She's only stowed after lying there {@link ShipRounds#IDLE_STOW} with nobody near. Her
 * skipper sells passage out and back ({@link ShipRounds#offers}).
 */
final class Fishers {
	/** How often harbours are seen to (ticks). */
	static final int CHECK_TICKS = 400;
	/** One smack out from a harbour at a time, at most every this long (ticks: half a day); given up for lost after this long out. */
	static final long GAP = 12000L, FORGET = 24000L * 2;
	static final float CHANCE = 0.4F;
	/** Her grounds lie this far out from the harbour (blocks), and at least this far out to sea ({@link Offshore#far}). */
	static final int GROUNDS_LEAST = 96, GROUNDS_MOST = 200;
	static final float GROUNDS_FAR = 0.15F;
	/** How near counts as there (blocks), and her sail on the way. (She fishes each ground a stop's length: {@link ShipRounds#stop}.) */
	static final double ARRIVE = 14.0;
	/** {@link Crew#mode} while she lies tied up at home between trips. */
	static final String MOORED = "moored";
	/** How many grounds a trip works (at least, and one more at most), and how far the next ground lies from the last (blocks). */
	static final int GROUNDS_A_TRIP = 2, NEXT_LEAST = 48, NEXT_MOST = 110;
	static final double SAIL = 0.6;
	/** Her catch if nobody saw her fish (her hands' own catch otherwise), landed into the realm's stores: cod and salmon (at least, at most), and what it earns the realm. */
	static final int COD_LEAST = 12, COD_MOST = 32, SALMON_LEAST = 4, SALMON_MOST = 16;
	static final long CATCH_PROFIT = 10L;
	/** Her crew besides her skipper. */
	static final int HANDS = 2;
	/** Ships aren't launched with a player this near their mooring. */
	static final double LAUNCH_HIDE = 28.0;

	/** A realm's smack: the one out (if any) and when she put out or was lost. */
	record Boat(Optional<UUID> ship, long at) {
		static final Codec<Boat> CODEC = RecordCodecBuilder.create(i -> i.group(
				UUIDUtil.CODEC.optionalFieldOf("ship").forGetter(Boat::ship),
				Codec.LONG.optionalFieldOf("at", -1L).forGetter(Boat::at))
			.apply(i, Boat::new));
	}

	/** Realm id → its smack, kept on the Overworld. */
	static final AttachmentType<Map<String, Boat>> BOATS = AttachmentRegistry.create(JaymosKingdoms.id("fishing_boats"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Boat.CODEC)));

	/** Not saved: each smack's fishing (or lying in port) done at (game time); one at it when the server started does a fresh spell. */
	private static final Map<UUID, Long> UNTIL = new HashMap<>();
	/** Not saved: each smack's grounds this trip, {fished, to fish}; since when she's lain at home with nobody near. */
	private static final Map<UUID, int[]> GROUNDS = new HashMap<>();
	private static final Map<UUID, Long> IDLE = new HashMap<>();

	private Fishers() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Fishers::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			UNTIL.clear();
			GROUNDS.clear();
			IDLE.clear();
		});
	}

	private static @Nullable Boat boat(MinecraftServer server, int realm) {
		return Factions.level(server).getAttachedOrElse(BOATS, Map.of()).get(Integer.toString(realm));
	}

	private static void put(MinecraftServer server, int realm, @Nullable Boat boat) {
		ServerLevel level = Factions.level(server);
		Map<String, Boat> all = new HashMap<>(level.getAttachedOrElse(BOATS, Map.of()));
		if (boat == null) {
			all.remove(Integer.toString(realm));
		} else {
			all.put(Integer.toString(realm), boat);
		}
		level.setAttached(BOATS, Map.copyOf(all));
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % CHECK_TICKS != 7) {
			return;
		}
		for (Faction f : Factions.all(server)) {
			// (village mods patch 7) a raft town's own fishers put out from its mooring too (TidalTowns), and a free island village's (Isles)
			boolean raft = Isles.port(server, f);
			if (!f.type().isRealm() && !raft || f.fallen()) {
				continue;
			}
			Navies.Harbour h = raft ? Isles.moor(level, f) : Navies.harbour(server, f.id());
			if (h == null || !level.isPositionEntityTicking(h.mooring())) {
				continue;
			}
			Boat b = boat(server, f.id());
			if (b != null && b.ship().isPresent()) {
				if (now - b.at() < FORGET) {
					continue;
				}
				put(server, f.id(), b = new Boat(Optional.empty(), now));
			}
			if (b != null && b.at() >= 0 && now - b.at() < GAP || level.getRandom().nextFloat() > CHANCE
				|| Raids.playerNear(level, h.mooring(), LAUNCH_HIDE)) {
				continue;
			}
			launch(level, f, h);
		}
	}

	/** A smack put out from {@code f}'s harbour for a fishing ground off it. */
	static @Nullable Ship launch(ServerLevel level, Faction f, Navies.Harbour h) {
		RandomSource random = level.getRandom();
		BlockPos ground = grounds(level, h, random);
		Crew crew = new Crew(Crew.Side.FISHER, f.id(), Pirates.merchantShip(random), h.mooring());
		crew.bound = ground;
		crew.mode = "outward";
		Fleet.Look look = new Fleet.Look(Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_FENCE, Blocks.SPRUCE_LOG, Fleet.block(f.color().getName() + "_wool"), null);
		Ship ship = Navies.launch(level, f, h, Fleet.Rig.SMACK, look, crew,
			new Corsairs.Complement(Pirates.SEA_CAPTAIN, Folk.GUARD, Folk.GUARD, HANDS, 0));
		if (ship != null) {
			put(level.getServer(), f.id(), new Boat(Optional.of(ship.getUUID()), level.getGameTime()));
			JaymosKingdoms.LOGGER.info("{} puts out from {} for the fishing grounds at {}", crew.name, f.name(), ground);
		}
		return ship;
	}

	/** The nearest standing realm whose harbour is within {@link Navies#MERCHANT_RANGE} of {@code at} (a smack met at sea is its), or null. */
	static @Nullable Faction harbourRealm(MinecraftServer server, BlockPos at) {
		Faction best = null;
		double bestD = Navies.MERCHANT_RANGE * Navies.MERCHANT_RANGE;
		for (Faction f : Factions.all(server)) {
			Navies.Harbour h = f.type().isRealm() && !f.fallen() ? Navies.harbour(server, f.id()) : null;
			double d = h == null ? Double.MAX_VALUE : Raids.horizontal(h.mooring(), at);
			if (d < bestD) {
				best = f;
				bestD = d;
			}
		}
		return best;
	}

	/**
	 * A boat already afloat at sea with her helm at {@code helm} ({@link SeaSites#smack}), cast off as {@code f}'s smack and
	 * manned by its fishermen: found fishing at {@code at}, she fishes her spell out and sails home with the catch. Not
	 * counted as the realm's own smack ({@link #BOATS}), so its harbour still sends its own. The ship, or null.
	 */
	static @Nullable Ship atSea(ServerLevel level, Faction f, BlockPos helm, BlockPos at) {
		Navies.Harbour h = Navies.harbour(level.getServer(), f.id());
		if (h == null) {
			return null;
		}
		Crew crew = new Crew(Crew.Side.FISHER, f.id(), Pirates.merchantShip(level.getRandom()), h.mooring());
		crew.bound = at;
		crew.mode = "fishing";
		Ship ship = Fleet.castOff(level, helm, crew);
		if (ship != null) {
			Corsairs.man(level, ship, crew, f, new Corsairs.Complement(Pirates.SEA_CAPTAIN, Folk.GUARD, Folk.GUARD, HANDS, 0));
			JaymosKingdoms.LOGGER.info("{} of {} is fishing at {}", crew.name, f.name(), at);
		}
		return ship;
	}

	/** A fishing ground off the harbour: open sea well out (by the land's lie, nothing loaded), or straight out if none is found. */
	private static BlockPos grounds(ServerLevel level, Navies.Harbour h, RandomSource random) {
		int y = Stacked.seaLevel(level) - 1;
		double out = Math.atan2(h.mooring().getZ() - h.shore().getZ(), h.mooring().getX() - h.shore().getX());
		for (int t = 0; t < 12; t++) {
			double angle = out + (random.nextDouble() - 0.5) * Math.PI;
			double r = GROUNDS_LEAST + random.nextDouble() * (GROUNDS_MOST - GROUNDS_LEAST);
			int x = h.mooring().getX() + Mth.floor(Math.cos(angle) * r), z = h.mooring().getZ() + Mth.floor(Math.sin(angle) * r);
			if (Offshore.far(level, x, z) >= GROUNDS_FAR) {
				return new BlockPos(x, y, z);
			}
		}
		return new BlockPos(h.mooring().getX() + Mth.floor(Math.cos(out) * GROUNDS_LEAST), y,
			h.mooring().getZ() + Mth.floor(Math.sin(out) * GROUNDS_LEAST));
	}

	/**
	 * Her skipper's helm ({@link Corsairs}): {heading, sail}, or null when she's done (landed her catch). Outward to her
	 * grounds, hove to fishing there a while, then homeward.
	 */
	static float @Nullable [] think(ServerLevel level, Ship ship, Crew crew) {
		long now = level.getGameTime();
		RandomSource random = level.getRandom();
		if (MOORED.equals(crew.mode)) {
			// tied up at home a while, then out again for fresh grounds
			long until = UNTIL.computeIfAbsent(ship.getUUID(), k -> now + ShipRounds.stop(random));
			if (idle(level, ship, crew, now)) {
				return null;
			}
			if (now < until) {
				return null;
			}
			UNTIL.remove(ship.getUUID());
			IDLE.remove(ship.getUUID());
			GROUNDS.remove(ship.getUUID());
			crew.bound = tripGrounds(level, crew, random);
			crew.mode = "outward";
			JaymosKingdoms.LOGGER.info("{} puts out again for the fishing grounds at {}", crew.name, crew.bound);
		}
		if ("fishing".equals(crew.mode)) {
			long until = UNTIL.computeIfAbsent(ship.getUUID(), k -> now + ShipRounds.stop(random));
			if (now >= until) {
				UNTIL.remove(ship.getUUID());
				int[] trip = GROUNDS.computeIfAbsent(ship.getUUID(), k -> new int[] {0, GROUNDS_A_TRIP + random.nextInt(2)});
				trip[0]++;
				if (trip[0] < trip[1]) {
					// on to fresh grounds a little way off
					crew.mode = "outward";
					crew.bound = nextGround(level, ship.blockPosition(), random);
				} else {
					crew.mode = "homeward";
					crew.bound = crew.home;
				}
			} else {
				// (her hands fish over her sides: Provisions, Corsairs' deckwork)
				return new float[] {ship.getYRot(), 0.0F};
			}
		}
		if (crew.bound == null) {
			crew.mode = "homeward";
			crew.bound = crew.home;
		}
		double d = Math.sqrt(Raids.horizontal(ship.blockPosition(), crew.bound));
		if (d < ARRIVE) {
			if ("homeward".equals(crew.mode)) {
				landed(level, ship, crew);
				return null;
			}
			crew.mode = "fishing";
			UNTIL.put(ship.getUUID(), now + ShipRounds.stop(random));
			return new float[] {ship.getYRot(), 0.0F};
		}
		if (!"homeward".equals(crew.mode)) {
			crew.mode = "outward";
		}
		crew.goal = crew.bound;
		return new float[] {Fleet.bearing(ship, crew.bound.getX() + 0.5, crew.bound.getZ() + 0.5), (float)(d < 30.0 ? SAIL * 0.5 : SAIL)};
	}

	/**
	 * She's home: her catch into the realm's stores, a little for its treasury, anyone who paid passage set ashore, and she
	 * ties up at her mooring a while ({@link #MOORED}).
	 */
	private static void landed(ServerLevel level, Ship ship, Crew crew) {
		MinecraftServer server = level.getServer();
		Faction f = Factions.get(server, crew.faction);
		RandomSource random = level.getRandom();
		if (f != null) {
			if (Storage.loaded(level, f)) {
				// what her hands landed on the grounds; a voyage made out of anyone's sight (nobody there to fish) brings home the usual
				Map<net.minecraft.world.item.Item, Integer> caught = Provisions.takeCatch(crew);
				if (caught.isEmpty()) {
					Storage.put(level, f, Items.COD, Mth.nextInt(random, COD_LEAST, COD_MOST));
					Storage.put(level, f, Items.SALMON, Mth.nextInt(random, SALMON_LEAST, SALMON_MOST));
				} else {
					caught.forEach((item, n) -> Storage.put(level, f, item, n));
				}
			}
			Factions.update(server, f.id(), x -> x.withTreasury(x.treasury() + CATCH_PROFIT));
			Boat b = boat(server, f.id());
			if (b != null && b.ship().map(ship.getUUID()::equals).orElse(false)) {
				// (still the harbour's own smack, home again: not given up for lost)
				put(server, f.id(), new Boat(b.ship(), level.getGameTime()));
			}
		}
		ShipRounds.setDown(level, ship, crew, crew.home, crew.faction);
		crew.mode = MOORED;
		GROUNDS.remove(ship.getUUID());
		UNTIL.put(ship.getUUID(), level.getGameTime() + ShipRounds.stop(random));
		JaymosKingdoms.LOGGER.info("{} lands her catch and ties up a while", crew.name);
	}

	/**
	 * Tied up at home with nobody within {@link ShipRounds#SEEN} for {@link ShipRounds#IDLE_STOW}: she's stowed (gone) and the
	 * harbour sends another in a while; true. A player near starts the count again.
	 */
	private static boolean idle(ServerLevel level, Ship ship, Crew crew, long now) {
		if (Raids.playerNear(level, ship.blockPosition(), ShipRounds.SEEN)) {
			IDLE.remove(ship.getUUID());
			return false;
		}
		long since = IDLE.computeIfAbsent(ship.getUUID(), k -> now);
		if (now - since < ShipRounds.IDLE_STOW) {
			return false;
		}
		MinecraftServer server = level.getServer();
		Boat b = boat(server, crew.faction);
		if (b != null && b.ship().map(ship.getUUID()::equals).orElse(false)) {
			put(server, crew.faction, new Boat(Optional.empty(), now));
		}
		forget(ship);
		JaymosKingdoms.LOGGER.info("{} lay long at home with nobody near: stowed", crew.name);
		Navies.stow(ship);
		return true;
	}

	/** What's kept here of a smack that's gone is let go. */
	private static void forget(Ship ship) {
		UNTIL.remove(ship.getUUID());
		GROUNDS.remove(ship.getUUID());
		IDLE.remove(ship.getUUID());
		ShipRounds.forget(ship);
	}

	/** Minutes till her spell on the grounds (or in port) is done; 0 when she's under way. */
	static long minutesLeft(ServerLevel level, Ship ship) {
		Long until = UNTIL.get(ship.getUUID());
		return until == null || until <= level.getGameTime() ? 0L : ShipRounds.minutes(until - level.getGameTime());
	}

	/** Whether she has more grounds to work this trip after the one she's on. */
	static boolean moreGrounds(Ship ship) {
		int[] trip = GROUNDS.get(ship.getUUID());
		return trip == null || trip[0] + 1 < trip[1];
	}

	/** A trip's first grounds: off her harbour (or raft town's mooring), else a little way out from her home. */
	private static BlockPos tripGrounds(ServerLevel level, Crew crew, RandomSource random) {
		MinecraftServer server = level.getServer();
		Faction f = Factions.get(server, crew.faction);
		Navies.Harbour h = f == null ? null : Isles.port(server, f) ? Isles.moor(level, f) : Navies.harbour(server, f.id());
		return h != null ? grounds(level, h, random) : nextGround(level, crew.home, random);
	}

	/** Fresh grounds {@link #NEXT_LEAST} to {@link #NEXT_MOST} from {@code from}, out at sea where it can be found. */
	private static BlockPos nextGround(ServerLevel level, BlockPos from, RandomSource random) {
		int y = Stacked.seaLevel(level) - 1;
		BlockPos fallback = null;
		for (int t = 0; t < 12; t++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			double r = NEXT_LEAST + random.nextDouble() * (NEXT_MOST - NEXT_LEAST);
			BlockPos at = new BlockPos(from.getX() + Mth.floor(Math.cos(angle) * r), y, from.getZ() + Mth.floor(Math.sin(angle) * r));
			if (Offshore.far(level, at.getX(), at.getZ()) >= GROUNDS_FAR) {
				return at;
			}
			if (fallback == null) {
				fallback = at;
			}
		}
		return fallback;
	}

	/** She went down: the harbour sends another in a while, and her sinker is hated for it. */
	static void lost(ServerLevel level, Ship ship, Crew crew, @Nullable ServerPlayer player) {
		forget(ship);
		MinecraftServer server = level.getServer();
		Faction f = Factions.get(server, crew.faction);
		if (f == null) {
			return;
		}
		put(server, f.id(), new Boat(Optional.empty(), level.getGameTime()));
		if (player != null) {
			Reputation.change(player, f, Navies.REP_SINK / 2);
		}
	}
}
