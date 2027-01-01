package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import net.minecraft.server.network.ServerConnectionListener;
import net.minecraft.server.network.ServerLoginPacketListenerImpl;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.jspecify.annotations.Nullable;

/**
 * Kingdoms that rise without a visit. Andy (2026-11-21): a village only became a settlement when a player came near
 * its bell, so the world held few realms to make war and trade with; "is it possible to have the player teleport to a
 * random village in each biome, so that it is loaded? or load them otherwise". No one is moved (no visible teleports):
 * in the background, one town at a time, the nearest Epic towns of each of the five lands round the world's spawn
 * ({@link EpicTowns#TOWNS}: plains, desert, savanna, snowy, taiga) have their chunks made with a ticket, as
 * {@link EpicTowns#foundFar} does for a story kingdom, and a kingdom is founded in each ({@link KingdomEvents#foundIn}),
 * until every land holds {@link #PER_LAND} kingdoms or none of its towns is left within {@link #RINGS} village spacings.
 * The ticket lapses once the town is founded or passed over, so its land then rests like any other unvisited land.
 * Which lands are done is read from the kingdoms that stand (the land round each seat); those with no town left are
 * saved ({@link Saved}), so a restart doesn't look through them all again.
 *
 * <p>It waits while anyone is joining and for {@link #JOIN_QUIET} after ({@link #joining}): a town's land keeps the Deck's
 * few worldgen threads busy for minutes, and a player joining then waited behind it for their own chunks until the join
 * gave up (2026-12-02, after each restart). A town being made ready is let go then, and looked for again later. Players
 * already on don't stop it, so it still runs in singleplayer, where the host is always on.
 */
public final class TownWakes {
	/** Kingdoms each land should hold before its towns are left to be found by players. */
	static final int PER_LAND = 2;
	/** How far round the world's spawn its towns are looked for, in village spacings (34 chunks each). */
	static final int RINGS = 8;
	/** How often (ticks) the next step is taken, how long the server must have run first, and how long a town's land may take to be made before it is passed over. */
	static final int STEP_TICKS = 40, START_AFTER = 1200, WAIT_TICKS = 1200;
	/** The chunks made round a town's start while it waits. */
	static final int LAND = 10;
	private static final TicketType WAKE = new TicketType(300L, TicketType.FLAG_LOADING);
	/** Ticks after a player has joined before the waking goes on: their own land is made first. */
	static final int JOIN_QUIET = 1200;
	/** The server tick before which the waking waits, set while someone is joining. */
	private static int quietUntil;

	/** Start chunks (packed) already founded in or passed over; the lands that have nothing left to look at. */
	private static final Set<Long> PASSED = new HashSet<>();
	private static final Set<String> EXHAUSTED = new HashSet<>();
	/** The town being made ready: its land, its start chunk, and since when (null: none). */
	private static @Nullable Waiting waiting;
	/**
	 * The waiting town's chunk made as far as its structure starts ({@link PoolPick#starts}), read before its land is made:
	 * a town that didn't start there is passed over at once (null: not asked yet).
	 */
	private static java.util.concurrent.@Nullable CompletableFuture<net.minecraft.server.level.ChunkResult<net.minecraft.world.level.chunk.ChunkAccess>> starts;

	private record Waiting(String town, ChunkPos chunk, long since) {
	}

	/** The search for the next land's nearest town, on a background thread ({@link TownSearch}). Null: none under way. */
	private static @Nullable Searching searching;
	/** Each spot's winning village, found by this session's searches (the five lands' towns share their spots). */
	private static Map<Long, Optional<Holder<Structure>>> winners = new ConcurrentHashMap<>();
	/** Lands whose search can't be taken as final: a spot was passed over for a reason that may not hold next time. */
	private static final Set<String> UNSURE = new HashSet<>();
	/** Each kingdom seat's land ({@link #land}), by seat; a seat never moves, and its land is the same each time. */
	private static final Map<Long, String> LANDS = new HashMap<>();
	/** Whether {@link #SAVED} has been read this session. */
	private static boolean read;

	/**
	 * What the searches found for good, kept with the world: the lands with nothing left (and how many kingdoms each held
	 * then: one fallen since, and it's looked through again) and the start chunks where no such town stands. Only for the
	 * same {@link #draw}: another set of villages, spawn or reach, and it's all looked through afresh.
	 */
	private record Saved(String draw, Map<String, Integer> lands, List<Long> passed) {
		static final Codec<Saved> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("draw").forGetter(Saved::draw),
			Codec.unboundedMap(Codec.STRING, Codec.INT).fieldOf("lands").forGetter(Saved::lands),
			Codec.LONG.listOf().fieldOf("passed").forGetter(Saved::passed)).apply(i, Saved::new));
	}

	private static final AttachmentType<Saved> SAVED = AttachmentRegistry.create(JaymosKingdoms.id("town_wakes"), b -> b.persistent(Saved.CODEC));

	private record Searching(String town, TownSearch search) {
	}

	private TownWakes() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(TownWakes::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			PASSED.clear();
			EXHAUSTED.clear();
			UNSURE.clear();
			LANDS.clear();
			quietUntil = 0;
			read = false;
			waiting = null;
			starts = null;
			stopSearch();
			// (a new map: a search still at its last spot writes into the old one)
			winners = new ConcurrentHashMap<>();
		});
		// (told to stop before the server waits for its background work)
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> stopSearch());
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() < START_AFTER || server.getTickCount() % STEP_TICKS != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		if (!level.structureManager().shouldGenerateStructures()) {
			return;
		}
		if (joining(server) || arriving(server)) {
			quietUntil = server.getTickCount() + JOIN_QUIET;
		}
		if (server.getTickCount() < quietUntil) {
			hold(level);
			return;
		}
		if (!read) {
			read = true;
			readSaved(level);
		}
		if (waiting == null) {
			if (behind(server)) {
				// (no new town's land is begun while the server is behind)
				return;
			}
			String town = nextLand(level);
			if (town == null) {
				stopSearch();
				return;
			}
			if (searching == null || !searching.town().equals(town)) {
				stopSearch();
				Optional<Holder.Reference<Structure>> structure = structure(level, town);
				if (structure.isEmpty()) {
					EXHAUSTED.add(town);
					return;
				}
				searching = new Searching(town, new TownSearch(level, List.of(structure.get()), ChunkPos.containing(level.getRespawnData().pos()), RINGS,
					Set.copyOf(PASSED), winners));
			}
			TownSearch search = searching.search();
			if (!search.done()) {
				return;
			}
			searching = null;
			if (search.failed()) {
				JaymosKingdoms.LOGGER.error("The search for a {} to raise a kingdom in broke off", town, search.error());
				EXHAUSTED.add(town);
				return;
			}
			ChunkPos next = search.found();
			if (next == null) {
				JaymosKingdoms.LOGGER.info("No {} left within {} spacings of spawn to raise a kingdom in", town, RINGS);
				EXHAUSTED.add(town);
				if (!UNSURE.contains(town)) {
					Saved was = saved(level);
					Map<String, Integer> lands = new HashMap<>(was.lands());
					lands.put(town, kingdoms(level, town));
					level.setAttached(SAVED, new Saved(was.draw(), Map.copyOf(lands), was.passed()));
				}
				return;
			}
			waiting = new Waiting(town, next, level.getGameTime());
			JaymosKingdoms.LOGGER.info("Waking the {} at chunk {} into a kingdom", town, next);
		}
		step(level, waiting);
	}

	/** The first land (an Epic town's id) still short of kingdoms and not yet looked through, or null. */
	private static @Nullable String nextLand(ServerLevel level) {
		for (String town : EpicTowns.TOWNS) {
			if (!EXHAUSTED.contains(town) && kingdoms(level, town) < PER_LAND) {
				return town;
			}
		}
		return null;
	}

	/** Kingdoms standing on {@code town}'s land (the town its seat's land takes). */
	static int kingdoms(ServerLevel level, String town) {
		int n = 0;
		for (Faction f : Factions.all(level.getServer(), FactionType.KINGDOM)) {
			if (!f.fallen() && EpicTowns.surface(level, f.seat()) && land(level, f.seat()).equals(town)) {
				n++;
			}
		}
		return n;
	}

	/**
	 * The town whose land {@code seat} is in, read without loading its chunk ({@link Loaded#biome}): this runs every step
	 * for every kingdom, most of them far from anyone, and loading their land on the server thread froze the server.
	 */
	private static String land(ServerLevel level, BlockPos seat) {
		return LANDS.computeIfAbsent(seat.asLong(), k -> EpicTowns.villageFor(Palette.of(Loaded.biome(level, seat))));
	}

	private static Optional<Holder.Reference<Structure>> structure(ServerLevel level, String town) {
		return level.registryAccess().lookupOrThrow(Registries.STRUCTURE).get(Identifier.parse(town));
	}

	/** Someone on the way in: logging in, or being sent the server's setup (and their land) before they appear. */
	static boolean joining(MinecraftServer server) {
		ServerConnectionListener listener = server.getConnection();
		if (listener == null) {
			return false;
		}
		List<Connection> all = listener.getConnections();
		// (the game's synchronized list: its own tick adds to it holding the same lock)
		synchronized (all) {
			for (Connection c : all) {
				if (c.isConnected() && (c.getPacketListener() instanceof ServerLoginPacketListenerImpl
					|| c.getPacketListener() instanceof ServerConfigurationPacketListenerImpl)) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * Someone on the way into the world after joining: telling their life story, held while their start is made, setting
	 * out, or just arrived with the land round them still being made ({@link ArrivalGround}). The worldgen threads are
	 * theirs then: on 2026-12-03 a life story set a player down in fresh land, and the Deck ran behind for over a minute
	 * until its watchdog stopped it.
	 */
	static boolean arriving(MinecraftServer server) {
		if (ArrivalGround.busy()) {
			return true;
		}
		for (net.minecraft.server.level.ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (LifeStory.departing(p) || StoryGround.waiting(p) || StoryGround.unseen(p)) {
				return true;
			}
		}
		return false;
	}

	/** Whether the server's average tick is over {@link ArrivalGround#BUSY_MS}. */
	static boolean behind(MinecraftServer server) {
		return server.getAverageTickTimeNanos() > ArrivalGround.BUSY_MS * 1_000_000L;
	}

	/** Someone is joining or arriving: the search stops, and a town being made ready is let go (not passed over) and its land's ticket taken off. */
	private static void hold(ServerLevel level) {
		stopSearch();
		if (waiting != null) {
			level.getChunkSource().removeTicketWithRadius(WAKE, waiting.chunk(), LAND);
			JaymosKingdoms.LOGGER.info("The waking of the {} at chunk {} waits: a player is joining or arriving", waiting.town(), waiting.chunk());
			waiting = null;
			starts = null;
		}
	}

	private static void stopSearch() {
		if (searching != null) {
			searching.search().cancel();
			searching = null;
		}
	}

	/** What a search's answers hang on: the seed, the spawn, the reach, and every structure drawn at the towns' spots. */
	private static String draw(ServerLevel level) {
		ChunkGeneratorStructureState state = Stacked.overworldGround(level).structures();
		Set<String> parts = new TreeSet<>();
		for (Holder<StructureSet> set : state.possibleStructureSets()) {
			List<StructureSet.StructureSelectionEntry> entries = set.value().structures();
			if (entries.stream().anyMatch(e -> SharedPools.epicTown(e.structure()))) {
				for (StructureSet.StructureSelectionEntry e : entries) {
					parts.add(e.structure().unwrapKey().map(k -> k.identifier().toString()).orElse("?") + "=" + e.weight());
				}
			}
		}
		return state.getLevelSeed() + " " + level.getRespawnData().pos().toShortString() + " " + RINGS + " " + RegionalStyles.DRAW + " " + parts.hashCode();
	}

	/** What's kept with the world, or an empty one if its draw isn't today's. */
	private static Saved saved(ServerLevel level) {
		String draw = draw(level);
		Saved s = level.getAttached(SAVED);
		return s != null && s.draw().equals(draw) ? s : new Saved(draw, Map.of(), List.of());
	}

	private static void readSaved(ServerLevel level) {
		Saved s = saved(level);
		PASSED.addAll(s.passed());
		s.lands().forEach((town, held) -> {
			if (kingdoms(level, town) >= held) {
				EXHAUSTED.add(town);
			}
		});
	}

	/** Its land made a step further; once it stands whole, the kingdom is founded or the town passed over. */
	private static void step(ServerLevel level, Waiting w) {
		if (level.getGameTime() - w.since() > WAIT_TICKS) {
			pass(w, "its land was not made in time");
			return;
		}
		Optional<Holder.Reference<Structure>> wanted = structure(level, w.town());
		if (starts == null) {
			starts = PoolPick.starts(level, w.chunk());
		}
		if (!starts.isDone()) {
			return;
		}
		net.minecraft.world.level.chunk.ChunkAccess startsChunk = starts.join().orElse(null);
		if (startsChunk != null && wanted.map(s -> startsChunk.getStartForStructure(s.value())).filter(StructureStart::isValid).isEmpty()) {
			// another village won the spot: its land isn't made for nothing
			passForGood(level, w, "no town started there");
			return;
		}
		if (Isles.small(level, w.chunk().getMiddleBlockX(), w.chunk().getMiddleBlockZ())) {
			passForGood(level, w, "it stands on a small island");
			return;
		}
		level.getChunkSource().addTicketWithRadius(WAKE, w.chunk(), LAND);
		LevelChunk chunk = level.getChunkSource().getChunkNow(w.chunk().x(), w.chunk().z());
		if (chunk == null) {
			return;
		}
		StructureStart start = wanted.map(s -> level.structureManager().getStartForStructure(s.value(), chunk)).orElse(null);
		if (start == null || !start.isValid()) {
			passForGood(level, w, "no town started there");
			return;
		}
		if (!EpicTowns.surface(level, start)) {
			passForGood(level, w, "it is not in the Overworld's band");
			return;
		}
		BoundingBox box = start.getBoundingBox();
		BlockPos middle = box.getCenter();
		if (Factions.realmNear(level.getServer(), middle, KingdomEvents.CAPITAL_SPACING) != null) {
			pass(w, "too near another kingdom's capital");
			return;
		}
		if (Factions.near(level.getServer(), middle, KingdomEvents.TOWN_RADIUS) != null) {
			pass(w, "another faction holds it");
			return;
		}
		if (!Loaded.made(level, box.minX(), box.minZ(), box.maxX(), box.maxZ())) {
			return;
		}
		if (behind(level.getServer())) {
			// (founding a kingdom is a lot of work for one tick: it waits for a tick the server has room for, and the wait
			// isn't counted against its land's time to be made)
			waiting = new Waiting(w.town(), w.chunk(), w.since() + STEP_TICKS);
			return;
		}
		Faction kingdom = EpicTowns.crown(level, start, w.town());
		if (kingdom == null) {
			pass(w, "no building in it is fit for a king");
			return;
		}
		JaymosKingdoms.LOGGER.info("{} rises in the {} at {} without a visit", kingdom.name(), w.town(), kingdom.seat());
		PASSED.add(w.chunk().pack());
		waiting = null;
		starts = null;
	}

	/** Passed over for what won't change: kept with the world, so no later start makes its land to find out again. */
	private static void passForGood(ServerLevel level, Waiting w, String why) {
		Saved was = saved(level);
		List<Long> passed = new ArrayList<>(was.passed());
		passed.add(w.chunk().pack());
		level.setAttached(SAVED, new Saved(was.draw(), was.lands(), List.copyOf(passed)));
		drop(w, why);
	}

	/** Passed over for what may be otherwise at the next start: it's looked at again then. */
	private static void pass(Waiting w, String why) {
		UNSURE.add(w.town());
		drop(w, why);
	}

	private static void drop(Waiting w, String why) {
		JaymosKingdoms.LOGGER.info("The {} at chunk {} is not woken: {}", w.town(), w.chunk(), why);
		PASSED.add(w.chunk().pack());
		waiting = null;
		starts = null;
	}
}
