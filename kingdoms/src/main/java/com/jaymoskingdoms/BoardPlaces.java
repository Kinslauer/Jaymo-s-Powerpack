package com.jaymoskingdoms;

import com.jaymoskingdoms.monsters.GreatLairs;
import com.jaymoskingdoms.player.faith.Temples;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

/**
 * The places on the {@link Board} (Andy's A-Life pick b2, 2026-12-18): every spot a band might make for, gathered from
 * the records the pack already keeps, never searched for in the world.
 * <ul>
 * <li>realm seats and villages ({@link Factions}, and MCA's own villages that no realm holds);</li>
 * <li>every kind of camp that stands ({@link Camps}: barbarian, bandit, orc, goblin, pirate, illager and the rest);</li>
 * <li>ruins and dungeons we keep a record of: the great lairs ({@link GreatLairs}), and the lost lodges, hunters' graves,
 * exiles' cabins and evoker towers out in the land ({@link Outliers});</li>
 * <li>landmarks ({@link Landmarks}); taverns (a realm's built {@code tavern}) and road inns ({@link WaysideInns});</li>
 * <li>shrines and temples ({@link Temples}, and the mountain shrines of {@link Outliers});</li>
 * <li>hunting grounds: a hunting lodge a realm built, a hunters' watch, and two spots out in the wild round each town
 * and camp (worked out from where it stands, so they're the same every time and need no saving);</li>
 * <li>mines ({@link Mines}), wells ({@link Wells}), and crossroads (where two {@link Roads King's Roads} meet, away
 * from the towns at their ends).</li>
 * </ul>
 * Gathered again every {@link #REFRESH} ticks. World-made dungeons and ruins have no record and finding them means a
 * costly search of the world, so they aren't on the board.
 */
final class BoardPlaces {
	/** How often the list is gathered again (ticks). */
	static final long REFRESH = 6000L;
	/** Hunting grounds round a town or camp: this far out (blocks), and none within this of a town. */
	static final int GROUND_NEAR = 120, GROUND_MORE = 100;
	static final double GROUND_CLEAR = 80.0;
	/** Crossroads: road points in the same cell of this size (blocks) count as one meeting, none this near a seat. */
	static final int CROSS_CELL = 24;
	static final double CROSS_CLEAR = 96.0;
	/** MCA villages this near a realm's seat are that realm's. */
	static final double TOWN_SAME = 96.0;

	enum Kind {
		SEAT, VILLAGE, CAMP, RUIN, LANDMARK, TAVERN, INN, SHRINE, HUNTING, MINE, WELL, CROSSROADS;

		/** People live here: a band of people sleeps in one. */
		boolean town() {
			return this == SEAT || this == VILLAGE;
		}

		/** A roof for the night: a town, an inn or a tavern. */
		boolean shelter() {
			return this == SEAT || this == VILLAGE || this == INN || this == TAVERN;
		}

		/** Out in the land, away from anyone's walls. */
		boolean wild() {
			return this == HUNTING || this == RUIN || this == LANDMARK || this == CROSSROADS || this == MINE;
		}
	}

	/**
	 * A place: its kind, where it is, the faction it belongs to (-1: no one's), its name (may be empty) and its sort
	 * (a camp's kind, an outlying building's kind; may be empty).
	 */
	record Place(Kind kind, BlockPos pos, int faction, String name, String sort) {
		String key() {
			return this.kind.name() + "@" + this.pos.getX() + "," + this.pos.getZ();
		}

		double dist(BlockPos at) {
			return Math.hypot(this.pos.getX() - at.getX(), this.pos.getZ() - at.getZ());
		}
	}

	private static List<Place> cache = List.of();
	private static Map<String, Place> byKey = Map.of();
	private static long gathered = -1L;

	private BoardPlaces() {
	}

	static void clear() {
		cache = List.of();
		byKey = Map.of();
		gathered = -1L;
	}

	/** Every place on the board now. */
	static List<Place> all(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (gathered < 0 || now - gathered >= REFRESH || now < gathered) {
			gathered = now;
			cache = List.copyOf(gather(server, level));
			Map<String, Place> keys = new HashMap<>();
			for (Place p : cache) {
				keys.put(p.key(), p);
			}
			byKey = Map.copyOf(keys);
		}
		return cache;
	}

	/** The place with {@code key} ({@link Place#key}), or null if it's gone. */
	static @Nullable Place get(MinecraftServer server, String key) {
		all(server);
		return byKey.get(key);
	}

	/** The nearest place to {@code at} that passes {@code test}, within {@code range}; null if none. */
	static @Nullable Place nearest(MinecraftServer server, BlockPos at, double range, Predicate<Place> test) {
		Place best = null;
		double bestD = range;
		for (Place p : all(server)) {
			double d = p.dist(at);
			if (d <= bestD && test.test(p)) {
				best = p;
				bestD = d;
			}
		}
		return best;
	}

	/** How many places of each kind (for the board's daily line). */
	static Map<Kind, Integer> counts(MinecraftServer server) {
		Map<Kind, Integer> out = new java.util.EnumMap<>(Kind.class);
		for (Place p : all(server)) {
			out.merge(p.kind(), 1, Integer::sum);
		}
		return out;
	}

	// ---- gathering ----------------------------------------------------------------------------------------------------

	private static List<Place> gather(MinecraftServer server, ServerLevel level) {
		List<Place> out = new ArrayList<>();
		List<BlockPos> towns = new ArrayList<>();
		for (Faction f : Factions.all(server)) {
			if (f.fallen()) {
				continue;
			}
			if (f.type().isRealm()) {
				out.add(new Place(Kind.SEAT, f.seat(), f.id(), f.name(), f.type().id()));
				towns.add(f.seat());
			} else if (f.type() == FactionType.VILLAGE) {
				out.add(new Place(Kind.VILLAGE, f.seat(), f.id(), f.name(), ""));
				towns.add(f.seat());
			} else if (f.type() == FactionType.BARBARIAN) {
				Camps.CampData data = Camps.data(server, f.id());
				if (data != null && data.clearedAt() < 0) {
					out.add(new Place(Kind.CAMP, data.center(), f.id(), f.name(), data.kind()));
				}
				continue;
			}
			// what the town has built: taverns, wells, a hunting lodge
			for (Works.Built b : Works.of(server, f.id()).built()) {
				if (b.ruined() != 0L) {
					continue;
				}
				BlockPos mid = new BlockPos((b.min().getX() + b.max().getX()) / 2, b.min().getY(), (b.min().getZ() + b.max().getZ()) / 2);
				switch (b.entry()) {
					case "tavern" -> out.add(new Place(Kind.TAVERN, mid, f.id(), f.name(), b.entry()));
					case "well" -> out.add(new Place(Kind.WELL, mid, f.id(), f.name(), b.entry()));
					case "hunting_lodge" -> out.add(new Place(Kind.HUNTING, mid, f.id(), f.name(), b.entry()));
					default -> {
					}
				}
			}
			Mines.Mine mine = Mines.of(server, f.id());
			if (mine != null) {
				out.add(new Place(Kind.MINE, mine.entrance(), f.id(), f.name(), ""));
			}
		}
		for (McaCompat.Town t : McaCompat.towns(level)) {
			boolean held = false;
			for (BlockPos seat : towns) {
				if (Math.hypot(seat.getX() - t.center().getX(), seat.getZ() - t.center().getZ()) < TOWN_SAME) {
					held = true;
					break;
				}
			}
			if (!held) {
				out.add(new Place(Kind.VILLAGE, t.center(), -1, t.name(), "mca"));
				towns.add(t.center());
			}
		}
		for (Temples.Temple t : Temples.all(server)) {
			if (level.dimension().identifier().toString().equals(t.world())) {
				out.add(new Place(Kind.SHRINE, t.center(), t.faction(), t.patron(), "temple"));
			}
		}
		for (Landmarks.Mark m : Landmarks.all(level)) {
			out.add(new Place(Kind.LANDMARK, m.pos(), -1, m.name(), m.type()));
		}
		for (Map.Entry<String, WaysideInns.Inn> e : level.getAttachedOrElse(WaysideInns.INNS, Map.<String, WaysideInns.Inn>of()).entrySet()) {
			if (e.getValue().at() != Roads.NONE) {
				out.add(new Place(Kind.INN, BlockPos.of(e.getValue().at()), -1, "", e.getKey()));
			}
		}
		for (GreatLairs.Lair lair : GreatLairs.all(server)) {
			if (lair.dimension() == level.dimension() && !lair.lifted()) {
				out.add(new Place(Kind.RUIN, lair.at(), -1, "", "lair_" + lair.kind().name().toLowerCase(java.util.Locale.ROOT)));
			}
		}
		for (Map.Entry<String, String> e : Outliers.sites(level).entrySet()) {
			String[] v = e.getValue().split(":");
			if (v.length < 3) {
				continue;
			}
			Kind kind = switch (v[0]) {
				case "hunter_grave", "lost_lodge", "exile_cabin", "evoker_tower" -> Kind.RUIN;
				case "mountain_shrine" -> Kind.SHRINE;
				case "hunter_watch" -> Kind.HUNTING;
				default -> null;
			};
			if (kind == null) {
				continue;
			}
			try {
				out.add(new Place(kind, Outliers.keyPos(e.getKey(), Integer.parseInt(v[2])), -1, "", v[0]));
			} catch (RuntimeException ex) {
				// (a site written some other way: left off the board)
			}
		}
		grounds(out, towns);
		crossroads(server, out, towns);
		return out;
	}

	/** Two hunting grounds out in the wild round each town and camp, the same every time. */
	private static void grounds(List<Place> out, List<BlockPos> towns) {
		List<Place> homes = new ArrayList<>();
		for (Place p : out) {
			if (p.kind() == Kind.SEAT || p.kind() == Kind.VILLAGE || p.kind() == Kind.CAMP) {
				homes.add(p);
			}
		}
		for (Place home : homes) {
			long seed = home.pos().asLong() * 0x9E3779B97F4A7C15L;
			for (int i = 0; i < 2; i++) {
				seed = seed * 6364136223846793005L + 1442695040888963407L;
				double angle = ((seed >>> 11) & 0xFFFF) / 65536.0 * Math.PI * 2.0;
				int r = GROUND_NEAR + (int)((seed >>> 33) % (GROUND_MORE + 1));
				BlockPos at = home.pos().offset((int)Math.round(Math.cos(angle) * r), 0, (int)Math.round(Math.sin(angle) * r));
				boolean clear = true;
				for (BlockPos t : towns) {
					if (Math.hypot(t.getX() - at.getX(), t.getZ() - at.getZ()) < GROUND_CLEAR) {
						clear = false;
						break;
					}
				}
				if (clear) {
					out.add(new Place(Kind.HUNTING, at, -1, "", "wild"));
				}
			}
		}
	}

	/** Where two King's Roads meet away from the towns at their ends. */
	private static void crossroads(MinecraftServer server, List<Place> out, List<BlockPos> towns) {
		Map<Long, Set<String>> cells = new HashMap<>();
		Map<Long, Long> where = new HashMap<>();
		for (Roads.Road road : Roads.network(server).roads()) {
			Set<Long> mine = new HashSet<>();
			for (long p : road.points()) {
				long cell = (((long)Math.floorDiv(BlockPos.getX(p), CROSS_CELL)) << 32) ^ (Math.floorDiv(BlockPos.getZ(p), CROSS_CELL) & 0xFFFFFFFFL);
				if (mine.add(cell)) {
					cells.computeIfAbsent(cell, c -> new HashSet<>()).add(road.key());
					where.putIfAbsent(cell, p);
				}
			}
		}
		List<BlockPos> found = new ArrayList<>();
		for (Map.Entry<Long, Set<String>> e : cells.entrySet()) {
			if (e.getValue().size() < 2) {
				continue;
			}
			BlockPos at = BlockPos.of(where.get(e.getKey()));
			boolean clear = true;
			for (BlockPos t : towns) {
				if (Math.hypot(t.getX() - at.getX(), t.getZ() - at.getZ()) < CROSS_CLEAR) {
					clear = false;
					break;
				}
			}
			for (BlockPos f : found) {
				if (clear && Math.hypot(f.getX() - at.getX(), f.getZ() - at.getZ()) < CROSS_CLEAR) {
					clear = false;
				}
			}
			if (clear) {
				found.add(at);
				out.add(new Place(Kind.CROSSROADS, at, -1, "", ""));
			}
		}
	}
}
