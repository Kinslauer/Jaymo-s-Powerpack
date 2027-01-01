package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Util;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.jspecify.annotations.Nullable;

/**
 * Epic towns for kingdoms raised from nothing (0.7.598). Andy, of a Grim Kingdoms citadel standing as a kingdom's seat
 * on open snow: "these structures should only spawn as fiefs or smaller villages allied to larger kingdoms that are
 * always from epic villages". So a kingdom the story start (or a whaler's shore, or a trader's second town) has to
 * make where no village stands no longer raises a lone castle: a village of the land's kind (vanilla's id, which Epic
 * Structures: Villages redraws into its towns; nothing of theirs is copied) is generated there the way
 * {@code /place structure} does, entered in its chunks as world generation would (so everything that reads villages
 * finds it), and the kingdom rises in it as in any town ({@link KingdomEvents#foundIn}). A town that would stand mostly
 * on water, or won't generate, is passed over, and the nearest town world generation made further out is looked for instead ({@link #foundFar}): never a lone castle.
 */
public final class EpicTowns {
	/** A town with more than this share of its pieces over water is passed over (a shore seat's half in the sea). */
	static final double WET_MOST = 0.25;
	/** Its bell is looked for this far round the town's middle (blocks). */
	static final int BELL_SEARCH = 96;
	/**
	 * How far (chunks) round the spot asked for a town's start is looked for, nearest first. One chunk alone was nearly
	 * always thrown out by the river and sea checks every village passes (Dynamic Waters' clearance, the raised sea), so no
	 * kingdom's town rose on the Overworld ground and each fell back to a lone castle.
	 */
	static final int START_SEARCH = 4;
	/** The most starts that pass those checks to look at the ground under (each loads its chunks) before giving up. */
	static final int GROUND_LOOKS = 3;
	/**
	 * The most time (ms) the background search may take once its first spot is tried: each try lays a whole town out and has
	 * its rivers checked. The first one in a session also loads (and upgrades) the towns' templates, 10-20 s on the Deck, so
	 * it isn't counted: counted from the start, and 2 s in all, one slow first try used up the time and the other spots were
	 * never looked at. No tick waits for it: whoever asked asks again ({@link #laying}).
	 */
	static final long SEARCH_MS = 90_000;
	/**
	 * Only an Epic town is crowned (Andy, 2026-11-18): where none can be raised at the spot, the nearest one world
	 * generation starts is looked for further out, {@link #FAR_RINGS} village spacings round it (a spacing is 34 chunks),
	 * worked out without making a chunk, on a background thread ({@link TownSearch}).
	 */
	static final int FAR_RINGS = 6;
	/**
	 * A far town's land is made in the background, up to this many chunks round its start, and it is passed over once no
	 * more of that land has come for this long (ticks): a slow machine is waited for, land that has stopped coming isn't.
	 * (Counted from when it was chosen, its 441 chunks outlasted the wait at 2-3 a second, and every far town was passed over
	 * in turn.) There is no other limit: each wait must bring a chunk more of those 441, so it always ends, and one on the
	 * whole would only send a slow machine on to begin the next town's land from nothing.
	 */
	static final int FAR_LAND = 10, FAR_WAIT_TICKS = 1200;
	/** Keeps a far town's chunks loaded (made, not run) while it waits; lapses on its own if the search is dropped. */
	private static final TicketType FAR = new TicketType(300L, TicketType.FLAG_LOADING);
	/** A far town, or the search for one, that nobody has asked after for this long (ticks) is let go: as long as its land is held. */
	static final long FAR_HELD = 300L;
	/** The start chunks (packed) found to hold no town, or no use, so not looked at again; and the spots a town was already tried to be raised at. */
	private static final Set<Long> PASSED = new HashSet<>(), RAISE_FAILED = new HashSet<>();
	/** The far town being waited on (null: none). */
	private static @Nullable Far far;

	/** A far town: where, how many chunks of its land are made, since when it has been no more, and when it was last asked after (game time). */
	private record Far(ChunkPos chunk, int made, long since, long asked) {
		/** Asked after {@code now}, with {@code land} chunks of its land made. */
		Far look(int land, long now) {
			return land > this.made ? new Far(this.chunk, land, now, now) : new Far(this.chunk, this.made, this.since, now);
		}
	}

	/**
	 * The searches for the nearest far town, by the spot asked from (its chunk, packed). Which village stands at a spot is
	 * found by laying towns out, which held the server thread 18 s for one search: only the answer is read there.
	 */
	private static final Map<Long, FarSearch> FAR_SEARCHES = new HashMap<>();
	/** Each spot's winning village, kept so a search after the next far town needn't draw the same spots again. */
	private static Map<Long, Optional<Holder<Structure>>> farWinners = new ConcurrentHashMap<>();

	private static final class FarSearch {
		final TownSearch search;
		final long begun = System.nanoTime();
		/** When it was last asked after (game time). */
		long asked;
		/** Its answer was read ({@link #foundFar}): none is left, or it broke off. False while it still looks. */
		boolean none;

		FarSearch(TownSearch search) {
			this.search = search;
		}
	}

	/**
	 * The towns being laid out for each spot (its chunk, packed), on a background thread ({@link #layOut}): a town's layout
	 * (a jigsaw village with every piece's ground height worked out from the noise) once held the server thread a whole
	 * minute, inside a whaler start's packet, and the watchdog killed the server. Read only once done.
	 */
	private static final Map<Long, Laying> LAYING = new HashMap<>();
	/**
	 * Spots whose kingdom was asked for by a caller that asks only once ({@link #foundLater}), and until when (game time)
	 * one is looked for further out: asked again each try until it is founded or no town is left.
	 */
	private static final Map<BlockPos, Long> LATER = new LinkedHashMap<>();

	/** The town being laid out round a spot, what came of it once done, and the word to stop (the server is stopping). */
	private record Laying(Holder.Reference<Structure> holder, String id, CompletableFuture<Tries> tries, AtomicBoolean stop) {
	}

	/** The towns that would start (nearest first, at most {@link #GROUND_LOOKS}), how many spots of how many were tried, and the time it took. */
	private record Tries(List<Laid> laid, int tried, int spots, long ms) {
	}

	/** A town laid out at a start chunk, not yet placed. */
	private record Laid(ChunkPos chunk, StructureStart start) {
	}

	/** How often (ticks) and how long (ticks) a background {@link #seek} tries. */
	static final int SEEK_EVERY = 20, SEEK_TICKS = 12000;
	/** Where a kingdom is being sought for a castle town with none to swear to, and until when (game time); null: nowhere. */
	private static @Nullable BlockPos seeking;
	private static long seekUntil;

	/** The five towns' ids (vanilla's villages, which Epic Structures redraws). */
	static final List<String> TOWNS = List.of("minecraft:village_plains", "minecraft:village_desert", "minecraft:village_savanna",
		"minecraft:village_snowy", "minecraft:village_taiga");
	/**
	 * Each Epic town's weight in the shared village pool ({@link SharedPools}); every other mod's village there weighs 1
	 * to 5 (Dungeons and Taverns' dappled forest village 19). At a spot where three or four of theirs also suit the land,
	 * an Epic town is still drawn about two times in three.
	 */
	static final int POOL_WEIGHT = 30;

	/**
	 * The land each town may stand on, wider than its biome tag (Andy: "can you make epic towns spawn the most often?").
	 * Epic towns only had vanilla's five village biomes (plains, desert, savanna, snowy plains, taiga, which Towns and
	 * Towers' tags hold to those and a few like them), so on most of the pack's land no Epic town could stand. Now every
	 * dry overworld biome takes the town of its land ({@link #villageFor}): forests, meadows, jungles and swamps the plains
	 * town, badlands the desert's, snowy groves the snowy one. Sea, rivers, beaches, bare peaks and slopes, mushroom
	 * islands and caves stay without. Read by {@code StructureBiomesMixin}.
	 */
	private static volatile Map<Structure, HolderSet<Biome>> lands = Map.of();

	private EpicTowns() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STARTING.register(server -> widen(server.registryAccess()));
		ServerTickEvents.END_SERVER_TICK.register(EpicTowns::seekTick);
		// (told to stop before the server waits for its background work)
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> stopLooking());
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			lands = Map.of();
			seeking = null;
			far = null;
			PASSED.clear();
			RAISE_FAILED.clear();
			stopLooking();
			LATER.clear();
			// (a new map: a search still at its last spot writes into the old one)
			farWinners = new ConcurrentHashMap<>();
		});
	}

	/** Every background search is told to stop at its next spot, and forgotten. */
	private static void stopLooking() {
		LAYING.values().forEach(laying -> laying.stop().set(true));
		LAYING.clear();
		FAR_SEARCHES.values().forEach(looking -> looking.search.cancel());
		FAR_SEARCHES.clear();
	}

	/** The land {@code structure} may stand on, if it is an Epic town; null for any other structure. */
	public static @Nullable HolderSet<Biome> lands(Structure structure) {
		return lands.get(structure);
	}

	private static void widen(RegistryAccess access) {
		lands = Map.of();
		Registry<Structure> structures = access.lookupOrThrow(Registries.STRUCTURE);
		Registry<Biome> biomes = access.lookupOrThrow(Registries.BIOME);
		Map<Structure, HolderSet<Biome>> out = new IdentityHashMap<>();
		for (String id : TOWNS) {
			Optional<Holder.Reference<Structure>> town = structures.get(Identifier.parse(id));
			if (town.isEmpty()) {
				continue;
			}
			Structure structure = town.get().value();
			List<Holder<Biome>> land = new ArrayList<>(structure.biomes().stream().toList());
			int own = land.size();
			for (Holder<Biome> biome : biomes.getTagOrEmpty(BiomeTags.IS_OVERWORLD)) {
				if (dryLand(biome) && villageFor(Palette.of(biome)).equals(id) && !land.contains(biome)) {
					land.add(biome);
				}
			}
			out.put(structure, HolderSet.direct(land));
			JaymosKingdoms.LOGGER.info("Epic town {}: {} biomes (its tag had {})", id, land.size(), own);
		}
		lands = out;
	}

	/** Dry land a town can stand on: no sea, river, beach, bare peak, mushroom island or cave. */
	static boolean dryLand(Holder<Biome> biome) {
		if (biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_DEEP_OCEAN) || biome.is(BiomeTags.IS_RIVER) || biome.is(BiomeTags.IS_BEACH)) {
			return false;
		}
		String name = biome.unwrapKey().map(key -> key.identifier().getPath()).orElse("");
		for (String not : List.of("ocean", "river", "beach", "shore", "peaks", "slopes", "mushroom", "cave", "deep_dark", "void", "underground")) {
			if (name.contains(not)) {
				return false;
			}
		}
		return true;
	}

	/**
	 * A castle town with no kingdom near to swear to (a seat compound, an Epic town with no building fit for a king): a
	 * kingdom is looked for in the nearest Epic town further out, in the background, until one is founded or none is left.
	 */
	static void seek(ServerLevel level, BlockPos from) {
		if (seeking == null) {
			seeking = from;
			seekUntil = level.getGameTime() + SEEK_TICKS;
		}
	}

	private static void seekTick(net.minecraft.server.MinecraftServer server) {
		if (server.getTickCount() % SEEK_EVERY != 0) {
			return;
		}
		letGo(Factions.level(server).getGameTime());
		if (!LATER.isEmpty()) {
			ServerLevel level = Factions.level(server);
			for (BlockPos at : List.copyOf(LATER.keySet())) {
				Faction town = KingdomEvents.foundTown(level, at);
				if (town != null || !laying(at) && (level.getGameTime() > LATER.get(at) || !farLeft(level, at))) {
					LATER.remove(at);
				}
			}
		}
		BlockPos from = seeking;
		if (from == null) {
			return;
		}
		ServerLevel level = Factions.level(server);
		if (level.getGameTime() <= seekUntil && (TownWakes.joining(server) || TownWakes.arriving(server) || TownWakes.behind(server))) {
			// (a far town's land waits while someone joins or arrives, or the server is behind; the look goes on after, its
			// time to be made counted from then)
			if (far != null) {
				far = new Far(far.chunk(), far.made(), level.getGameTime(), level.getGameTime());
			}
			return;
		}
		if (level.getGameTime() > seekUntil || foundFar(level, from) != null || !farLeft(level, from)) {
			seeking = null;
		}
	}

	/**
	 * What nobody asks after any more (a realm founded meanwhile, a player gone) is let go: the far town waited on, so a
	 * later caller looks for the one nearest itself, and the searches, which stop. Not passed over: it may be looked at again.
	 */
	private static void letGo(long now) {
		if (far != null && now - far.asked() > FAR_HELD) {
			far = null;
		}
		FAR_SEARCHES.values().removeIf(looking -> {
			if (now - looking.asked <= FAR_HELD) {
				return false;
			}
			looking.search.cancel();
			return true;
		});
	}

	/** The village id for {@code land}: vanilla's five, which Epic Structures redraws. */
	static String villageFor(Palette land) {
		if (land == Palette.DESERT || land == Palette.BADLANDS) {
			return "minecraft:village_desert";
		}
		if (land == Palette.SAVANNA || land == Palette.VELD) {
			return "minecraft:village_savanna";
		}
		if (land == Palette.SNOWY) {
			return "minecraft:village_snowy";
		}
		if (land == Palette.TAIGA) {
			return "minecraft:village_taiga";
		}
		return "minecraft:village_plains";
	}

	/**
	 * A new kingdom in a town raised at {@code at}; null (nothing raised) if no town would do there, or while its towns are
	 * still being laid out in the background ({@link #laying}: asked again later). The layout never runs on the server
	 * thread; only the checks of the land under the towns laid out, and the placing, do.
	 */
	static @Nullable Faction found(ServerLevel level, BlockPos at) {
		ChunkPos centre = ChunkPos.containing(at);
		// (a spot already tried is not laid out again: a job waiting on a kingdom asks each second)
		if (RAISE_FAILED.contains(centre.pack())) {
			return null;
		}
		Laying laying = LAYING.get(centre.pack());
		if (laying == null) {
			if (Isles.small(level, at.getX(), at.getZ())) {
				RAISE_FAILED.add(centre.pack());
				JaymosKingdoms.LOGGER.info("No kingdom is raised at {}: it is a small island", at);
				return null;
			}
			String id = villageFor(Palette.at(level, at));
			Optional<Holder.Reference<Structure>> holder = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).get(Identifier.parse(id));
			if (holder.isEmpty()) {
				return null;
			}
			AtomicBoolean stop = new AtomicBoolean();
			LAYING.put(centre.pack(), new Laying(holder.get(), id, layOut(level, holder.get(), centre, stop), stop));
			return null;
		}
		if (!laying.tries().isDone()) {
			return null;
		}
		LAYING.remove(centre.pack());
		RAISE_FAILED.add(centre.pack());
		String id = laying.id();
		Tries tries;
		try {
			tries = laying.tries().join();
		} catch (RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("The {} by {} couldn't be laid out", id, at, e);
			tries = new Tries(List.of(), 0, 0, 0L);
		}
		StructureStart start = null;
		ChunkPos origin = null;
		int looks = 0;
		for (Laid tried : tries.laid()) {
			if (wet(level, tried.start())) {
				if (++looks >= GROUND_LOOKS) {
					break;
				}
				continue;
			}
			start = tried.start();
			origin = tried.chunk();
			break;
		}
		if (start == null) {
			JaymosKingdoms.LOGGER.info("No {} would generate by {} ({} of {} spots tried in {} ms, {} laid out there in water)", id, at, tries.tried(),
				tries.spots(), tries.ms(), looks);
			return null;
		}
		place(level, laying.holder().value(), start, origin);
		return crown(level, start, id);
	}

	/** Whether the towns for a kingdom at {@code at} are still being laid out, or are laid out and not yet looked at ({@link #found}). */
	static boolean laying(BlockPos at) {
		return LAYING.containsKey(ChunkPos.containing(at).pack());
	}

	/**
	 * {@link KingdomEvents#foundTown} for a caller that asks only once: if its towns are still being laid out, it is asked
	 * again each {@link #SEEK_EVERY} ticks until they are, and the kingdom founded then; if none will do there, it goes on being
	 * asked while the nearest further out is looked for and its land made ({@link #farLeft}), for {@link #SEEK_TICKS} at most.
	 */
	static void foundLater(ServerLevel level, BlockPos at) {
		if (KingdomEvents.foundTown(level, at) == null && farLeft(level, at)) {
			LATER.putIfAbsent(at, level.getGameTime() + SEEK_TICKS);
		}
	}

	/**
	 * Lays {@code holder}'s town out at the chunks round {@code centre}, nearest first, on a background thread, as world
	 * generation lays structures out (by the Overworld's ground, read here on the server thread): the first
	 * {@link #GROUND_LOOKS} that will start, within {@link #SEARCH_MS} of the first try, or until {@code stop}. Nothing is placed.
	 */
	private static CompletableFuture<Tries> layOut(ServerLevel level, Holder.Reference<Structure> holder, ChunkPos centre, AtomicBoolean stop) {
		List<ChunkPos> around = new ArrayList<>();
		for (int dx = -START_SEARCH; dx <= START_SEARCH; dx++) {
			for (int dz = -START_SEARCH; dz <= START_SEARCH; dz++) {
				around.add(new ChunkPos(centre.x() + dx, centre.z() + dz));
			}
		}
		around.sort(java.util.Comparator.comparingInt(c -> (c.x() - centre.x()) * (c.x() - centre.x()) + (c.z() - centre.z()) * (c.z() - centre.z())));
		// (in a One Dimension world, the Overworld band's own generator: GrandSeats#generate)
		Stacked.Ground ground = Stacked.overworldGround(level);
		ResourceKey<Level> dimension = level.dimension();
		RegistryAccess registries = level.registryAccess();
		StructureTemplateManager templates = level.getStructureTemplateManager();
		long seed = level.getSeed();
		return CompletableFuture.supplyAsync(() -> {
			List<Laid> laid = new ArrayList<>();
			long begun = System.nanoTime(), counted = begun;
			int spots = 0;
			for (ChunkPos c : around) {
				if (stop.get() || laid.size() >= GROUND_LOOKS || spots > 0 && System.nanoTime() - counted > SEARCH_MS * 1_000_000L) {
					break;
				}
				StructureStart tried = GrandSeats.generate(dimension, registries, templates, seed, holder, c, ground);
				if (tried != null) {
					laid.add(new Laid(c, tried));
				}
				if (spots++ == 0) {
					// (the first try loaded the templates: the time is counted from here)
					counted = System.nanoTime();
				}
			}
			return new Tries(laid, spots, around.size(), (System.nanoTime() - begun) / 1_000_000L);
		}, Util.backgroundExecutor());
	}

	/** A new kingdom in {@code start}, a town made in its chunks, round its bell; null if no building there will do. */
	static @Nullable Faction crown(ServerLevel level, StructureStart start, String id) {
		BoundingBox box = start.getBoundingBox();
		BlockPos middle = box.getCenter();
		Optional<BlockPos> bell = bellIn(level, box, middle);
		BlockPos seat = bell.orElse(level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, middle));
		JaymosKingdoms.LOGGER.info("Raising a kingdom in the {} at {} ({} by {})", id, seat, box.getXSpan(), box.getZSpan());
		return KingdomEvents.foundIn(level, seat, start);
	}

	/**
	 * The bell nearest the town's middle, within {@link #BELL_SEARCH}, looked for in the town's own chunks that are loaded
	 * (every caller has them loaded). A search {@link #BELL_SEARCH} round its middle reached 13 chunks across, past the
	 * town's land, and the points of interest of chunks not loaded were read from disk (and the chunks loaded) on the
	 * server thread, which could wait past the watchdog while the worldgen threads were busy.
	 */
	private static Optional<BlockPos> bellIn(ServerLevel level, BoundingBox box, BlockPos middle) {
		PoiManager poi = level.getPoiManager();
		BlockPos best = null;
		double bestDist = (double)BELL_SEARCH * BELL_SEARCH;
		for (int cx = SectionPos.blockToSectionCoord(box.minX()); cx <= SectionPos.blockToSectionCoord(box.maxX()); cx++) {
			for (int cz = SectionPos.blockToSectionCoord(box.minZ()); cz <= SectionPos.blockToSectionCoord(box.maxZ()); cz++) {
				if (level.getChunkSource().getChunkNow(cx, cz) == null) {
					continue;
				}
				ChunkPos chunk = new ChunkPos(cx, cz);
				// (radius 0: this chunk's sections only, checked against its blocks)
				poi.ensureLoadedAndValid(level, new BlockPos(chunk.getMinBlockX() + 8, middle.getY(), chunk.getMinBlockZ() + 8), 0);
				for (BlockPos p : (Iterable<BlockPos>)poi.getInChunk(h -> h.is(PoiTypes.MEETING), chunk, PoiManager.Occupancy.ANY).map(PoiRecord::getPos)::iterator) {
					double d = p.distSqr(middle);
					if (d <= bestDist) {
						best = p;
						bestDist = d;
					}
				}
			}
		}
		return Optional.ofNullable(best);
	}

	/** The Epic towns' structures. */
	private static HolderSet<Structure> towns(ServerLevel level) {
		Registry<Structure> structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		List<Holder<Structure>> out = new ArrayList<>();
		for (String id : TOWNS) {
			structures.get(Identifier.parse(id)).ifPresent(out::add);
		}
		return HolderSet.direct(out);
	}

	/**
	 * The search for the nearest Epic town's start world generation makes beyond the ones passed over, within
	 * {@link #FAR_RINGS} spacings of {@code from}: the one under way from there, else a new one.
	 */
	private static FarSearch farSearch(ServerLevel level, BlockPos from) {
		ChunkPos centre = ChunkPos.containing(from);
		FarSearch looking = FAR_SEARCHES.get(centre.pack());
		if (looking == null) {
			// (a world made without structures has none: nothing to look for)
			List<Holder<Structure>> towns = level.structureManager().shouldGenerateStructures() ? towns(level).stream().toList() : List.of();
			looking = new FarSearch(new TownSearch(level, towns, centre, FAR_RINGS, PASSED, farWinners));
			FAR_SEARCHES.put(centre.pack(), looking);
		}
		looking.asked = level.getGameTime();
		return looking;
	}

	/**
	 * Whether the towns at {@code from} are still being laid out ({@link #laying}), a far town is being waited on, or another is
	 * still being looked for or to look at. False only once {@link #foundFar}, asked first, has read that none is left.
	 */
	static boolean farLeft(ServerLevel level, BlockPos from) {
		return laying(from) || far != null || !farSearch(level, from).none;
	}

	/** How many chunks of a far town's land ({@link #FAR_LAND} round {@code centre}) are made and loaded. */
	private static int landMade(ServerLevel level, ChunkPos centre) {
		int made = 0;
		for (int dx = -FAR_LAND; dx <= FAR_LAND; dx++) {
			for (int dz = -FAR_LAND; dz <= FAR_LAND; dz++) {
				if (level.getChunkSource().getChunkNow(centre.x() + dx, centre.z() + dz) != null) {
					made++;
				}
			}
		}
		return made;
	}

	/**
	 * A new kingdom in the nearest Epic town that is not too near another faction, further out than the spot asked for: the
	 * town world generation made there (never one laid over it). It is looked for ({@link TownSearch}) and its land made
	 * ({@link #FAR_LAND}) in the background, a try at a time, so neither holds the server: null (try again later) until it
	 * stands ready, and then also null if it holds no building fit for a king, when the next is looked for. {@link #farLeft}
	 * says if any is left: null alone doesn't.
	 */
	static @Nullable Faction foundFar(ServerLevel level, BlockPos from) {
		long now = level.getGameTime();
		if (far == null) {
			FarSearch search = farSearch(level, from);
			if (!search.search.done()) {
				return null;
			}
			if (search.search.failed()) {
				search.none = true;
				JaymosKingdoms.LOGGER.error("The search for an Epic town further out than {} broke off", from, search.search.error());
				return null;
			}
			ChunkPos next = search.search.found();
			if (next == null) {
				search.none = true;
				JaymosKingdoms.LOGGER.info("No Epic town left to look at within {} spacings of {}", FAR_RINGS, from);
				return null;
			}
			FAR_SEARCHES.remove(ChunkPos.containing(from).pack());
			if (PASSED.contains(next.pack())) {
				// (looked at for another caller meanwhile: the next try looks for the one after it)
				return null;
			}
			far = new Far(next, 0, now, now);
			JaymosKingdoms.LOGGER.info("Looking for a kingdom in the Epic town at chunk {} (from {}; found in {} ms)", next, from,
				(System.nanoTime() - search.begun) / 1_000_000L);
		}
		far = far.look(landMade(level, far.chunk()), now);
		Far looking = far;
		if (now - looking.since() > FAR_WAIT_TICKS) {
			int side = 2 * FAR_LAND + 1;
			return pass(looking, "its land has stopped being made (" + looking.made() + " of " + side * side + " chunks)");
		}
		if (Isles.small(level, looking.chunk().getMiddleBlockX(), looking.chunk().getMiddleBlockZ())) {
			// (before its land is made)
			return pass(looking, "it stands on a small island");
		}
		level.getChunkSource().addTicketWithRadius(FAR, looking.chunk(), FAR_LAND);
		LevelChunk chunk = level.getChunkSource().getChunkNow(looking.chunk().x(), looking.chunk().z());
		if (chunk == null) {
			return null;
		}
		HolderSet<Structure> towns = towns(level);
		StructureStart start = null;
		String id = "";
		String skipped = null;
		for (Holder<Structure> town : towns) {
			StructureStart there = level.structureManager().getStartForStructure(town.value(), chunk);
			if (there != null && there.isValid()) {
				if (!surface(level, there)) {
					skipped = Stacked.realm(level, there.getBoundingBox().getCenter().getY()).identifier().toString();
					continue;
				}
				start = there;
				id = town.unwrapKey().map(k -> k.identifier().toString()).orElse("");
				break;
			}
		}
		if (start == null) {
			return pass(looking, skipped != null ? "its town is in " + skipped + ", not the Overworld" : "no town started there");
		}
		BoundingBox box = start.getBoundingBox();
		BlockPos middle = box.getCenter();
		if (Factions.realmNear(level.getServer(), middle, KingdomEvents.CAPITAL_SPACING) != null) {
			return pass(looking, "too near another kingdom's capital");
		}
		if (!Loaded.made(level, box.minX(), box.minZ(), box.maxX(), box.maxZ())) {
			return null;
		}
		if (Factions.near(level.getServer(), middle, KingdomEvents.TOWN_RADIUS) != null) {
			return pass(looking, "another faction holds it");
		}
		Faction kingdom = crown(level, start, id);
		return kingdom != null ? done(kingdom) : pass(looking, "no building in it is fit for a king");
	}

	/** The far town being waited on is founded in: the search is over. */
	private static Faction done(Faction kingdom) {
		if (far != null) {
			PASSED.add(far.chunk().pack());
		}
		far = null;
		return kingdom;
	}

	/** The far town is given up on, for {@code why}; the next is looked at on the next try. */
	private static @Nullable Faction pass(Far looking, String why) {
		JaymosKingdoms.LOGGER.info("The Epic town at chunk {} is passed over: {}", looking.chunk(), why);
		PASSED.add(looking.chunk().pack());
		far = null;
		return null;
	}

	/** Whether the town stands in the Overworld's band (a One Dimension world's other bands share its town spots; in an ordinary world always). */
	static boolean surface(ServerLevel level, StructureStart start) {
		return surface(level, start.getBoundingBox().getCenter());
	}

	/** Whether {@code pos} is in the Overworld's band. */
	static boolean surface(ServerLevel level, BlockPos pos) {
		return Stacked.at(level, pos, Level.OVERWORLD);
	}

	/** Whether more than {@link #WET_MOST} of its pieces stand over water. */
	private static boolean wet(ServerLevel level, StructureStart start) {
		int all = 0, wet = 0;
		for (StructurePiece piece : start.getPieces()) {
			BlockPos c = piece.getBoundingBox().getCenter();
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, c);
			all++;
			if (!level.getFluidState(top.below()).isEmpty()) {
				wet++;
			}
		}
		return all == 0 || wet > all * WET_MOST;
	}

	/** Places it chunk by chunk as world generation would, and enters it (its start and references) in its chunks. */
	private static void place(ServerLevel level, Structure structure, StructureStart start, ChunkPos origin) {
		ChunkGenerator generator = level.getChunkSource().getGenerator();
		RandomSource random = level.getRandom();
		BoundingBox box = start.getBoundingBox();
		long from = origin.pack();
		for (int cx = SectionPos.blockToSectionCoord(box.minX()); cx <= SectionPos.blockToSectionCoord(box.maxX()); cx++) {
			for (int cz = SectionPos.blockToSectionCoord(box.minZ()); cz <= SectionPos.blockToSectionCoord(box.maxZ()); cz++) {
				ChunkPos chunk = new ChunkPos(cx, cz);
				ChunkAccess access = level.getChunk(cx, cz);
				start.placeInChunk(level, level.structureManager(), generator, random,
					new BoundingBox(chunk.getMinBlockX(), level.getMinY(), chunk.getMinBlockZ(), chunk.getMaxBlockX(), level.getMaxY(), chunk.getMaxBlockZ()),
					chunk);
				if (cx == origin.x() && cz == origin.z()) {
					access.setStartForStructure(structure, start);
				}
				access.addReferenceForStructure(structure, from);
				access.markUnsaved();
			}
		}
	}
}
