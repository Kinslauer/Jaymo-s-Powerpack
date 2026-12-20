package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import org.jspecify.annotations.Nullable;

/**
 * (Andy 2026-12-16: "all these should be world gen, and have chances to spawn near kingdoms") Orc war camps, goblin
 * villages, lone barbarian camps and pirate coves placed by the seed, as vanilla places its structures: the Overworld is cut
 * into squares {@link #SPACING} chunks a side, and each square may hold one of each kind ({@link Kind}), at a chunk the
 * seed picks in it. A site whose country, ground and distance fit ({@link #seedFits}) has its camp built and manned
 * (as {@link Camps} raises one in play) the first time its land is made: Chunky's pre-gen fills them in, so they're there
 * before anyone walks up, and on maps and Distant Horizons as soon as the land is. Built one at a time, at most one every
 * {@link #FOUND_EVERY} ticks, its land held loaded meanwhile, so pre-gen never stalls the server; never on Peaceful (a
 * site waits for its land to load again). Every site is tried once ({@link #DONE}). The camps that rise in play near a
 * kingdom with none of its own still do, on top of these; these raid the nearest kingdom in reach like any camp.
 * Illager camps stay Illager Structures' places and the ones rising in play (Andy's k5). The "Raised by another people"
 * start wakes at the nearest of these first ({@link #nearestFree}, {@link RaisedCamps}).
 */
final class WildCamps {
	// ================================================================================================================
	// Tuning
	/** A square's side (chunks; about a thousand blocks), and the border inside it no site is picked in (chunks). */
	static final int SPACING = 64, SEPARATION = 16;
	/** No site this near the world's spawn (blocks): new players start round it. */
	static final int SPAWN_CLEAR = 400;
	/** No site this near a village's bell (blocks), read in the loaded land as it's built (the settlements' own are {@link Camps#open}'s). */
	static final int BELL_CLEAR = (int)Camps.MIN_DISTANCE;
	/** At most one camp built this often (ticks), and a site's land waited on at most this long before it goes to the back (ticks). */
	static final int FOUND_EVERY = 60, LAND_WAIT = 600;
	/** Chunks out each way from a site held loaded while it's built (its clearing and the spots round it {@link RaisedCamps} tries). */
	static final int LAND = 3;
	/** How often (ticks) the site being built is looked at. */
	static final int CHECK_EVERY = 20;
	// ================================================================================================================

	/** The kinds placed: the camp kind ({@link Camps.CampData#kind}) and the seed's salt for its squares. */
	enum Kind {
		ORC(OrcCamps.KIND, 14357917), GOBLIN(GoblinVillages.KIND, 14357918), BARBARIAN(Camps.BARBARIAN, 14357919), PIRATE(PirateCoves.KIND, 14357920);

		final String camp;
		final int salt;

		Kind(String camp, int salt) {
			this.camp = camp;
			this.salt = salt;
		}

		static @Nullable Kind of(String camp) {
			for (Kind k : values()) {
				if (k.camp.equals(camp)) {
					return k;
				}
			}
			return null;
		}
	}

	/** A site: its kind, its square, and its middle (y 0: only x and z mean anything). */
	record Site(Kind kind, int rx, int rz, BlockPos at) {
		String key() {
			return kind.name() + ":" + rx + ":" + rz;
		}
	}

	/** The sites tried so far, by {@link Site#key}. Saved on the Overworld. */
	static final AttachmentType<List<String>> DONE = AttachmentRegistry.create(JaymosKingdoms.id("wild_camps_done"),
		builder -> builder.persistent(Codec.STRING.listOf()));

	/** Keeps a site's land loaded while its camp is built; lapses once it's over. */
	private static final TicketType HOLD = new TicketType(100L, TicketType.FLAG_LOADING);

	/** Sites whose land loaded, waiting to be built (server thread only). */
	private static final Map<String, Site> PENDING = new LinkedHashMap<>();
	/** Sites the seed turned down this run, not read again (server thread only). */
	private static final Set<String> REJECTED = new HashSet<>();
	private static @Nullable Site active;
	private static long activeSince, nextAt;

	private WildCamps() {
	}

	static void register() {
		ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> {
			if (level != Factions.level(level.getServer())) {
				return;
			}
			loaded(level, chunk.getPos());
		});
		ServerTickEvents.END_SERVER_TICK.register(WildCamps::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			PENDING.clear();
			REJECTED.clear();
			ASKED.clear();
			active = null;
			nextAt = 0L;
		});
	}

	/** The site of {@code kind} in square {@code rx, rz}: the chunk the seed picks there, as vanilla's random spread does. */
	static Site site(ServerLevel level, Kind kind, int rx, int rz) {
		WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0L));
		random.setLargeFeatureWithSalt(level.getSeed(), rx, rz, kind.salt);
		int span = SPACING - SEPARATION;
		int cx = rx * SPACING + random.nextInt(span), cz = rz * SPACING + random.nextInt(span);
		return new Site(kind, rx, rz, new BlockPos((cx << 4) + 8, 0, (cz << 4) + 8));
	}

	/** {@code chunk} was loaded: any site whose middle is in it, untried and fit by the seed, waits to be built. */
	private static void loaded(ServerLevel level, ChunkPos chunk) {
		int rx = Math.floorDiv(chunk.x(), SPACING), rz = Math.floorDiv(chunk.z(), SPACING);
		for (Kind kind : Kind.values()) {
			Site s = site(level, kind, rx, rz);
			if ((s.at().getX() >> 4) != chunk.x() || (s.at().getZ() >> 4) != chunk.z()) {
				continue;
			}
			String key = s.key();
			if (PENDING.containsKey(key) || REJECTED.contains(key) || done(level.getServer(), key)) {
				continue;
			}
			if (seedFits(level, s)) {
				PENDING.put(key, s);
			} else {
				REJECTED.add(key);
			}
		}
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % CHECK_EVERY != 0 || level.getDifficulty() == Difficulty.PEACEFUL) {
			return;
		}
		if (active == null) {
			if (now < nextAt || PENDING.isEmpty()) {
				return;
			}
			String key = PENDING.keySet().iterator().next();
			active = PENDING.remove(key);
			activeSince = now;
			if (done(server, key)) {
				active = null;
				return;
			}
		}
		Site s = active;
		BlockPos at = s.at();
		level.getChunkSource().addTicketWithRadius(HOLD, ChunkPos.containing(at), LAND);
		int reach = LAND * 16 - 8;
		if (!Loaded.made(level, at.getX() - reach, at.getZ() - reach, at.getX() + reach, at.getZ() + reach) || villageStartsOwed(level, at)) {
			if (now - activeSince > LAND_WAIT) {
				// (its land is slow to come: another's turn, this one after; its village starts asked for again then)
				PENDING.put(s.key(), s);
				ASKED.clear();
				active = null;
			}
			return;
		}
		active = null;
		nextAt = now + FOUND_EVERY;
		markDone(server, s.key());
		Faction realm = RaisedCamps.nearestRealm(server, at);
		Faction camp = found(level, s.kind().camp, at, realm == null ? null : realm.seat());
		JaymosKingdoms.LOGGER.info("Wild {} camp site at {}, {}: {}", s.kind().camp, at.getX(), at.getZ(),
			camp == null ? "the ground wouldn't take it" : "raised " + camp.name());
	}

	/**
	 * Whether the seed's column at {@code s} could take its camp (nothing made to read it): far enough from the world's
	 * spawn, in its kind's country, dry, the ground near flat across it, and (a cove) on a coast.
	 */
	static boolean seedFits(ServerLevel level, Site s) {
		BlockPos at = s.at();
		BlockPos spawn = level.getRespawnData().pos();
		if (flat(at, spawn) < (double)SPAWN_CLEAR * SPAWN_CLEAR || !level.getWorldBorder().isWithinBounds(at)) {
			return false;
		}
		Holder<Biome> biome = biomeAt(level, at.getX(), at.getZ());
		boolean country = switch (s.kind()) {
			case ORC -> OrcCamps.country(biome);
			case GOBLIN -> GoblinVillages.country(biome);
			case BARBARIAN -> !wet(biome);
			case PIRATE -> !wet(biome) && seaNear(level, at);
		};
		if (!country) {
			return false;
		}
		int span = s.kind() == Kind.PIRATE ? PirateCoves.RADIUS : RaisedCamps.SEED_SPAN;
		int spread = s.kind() == Kind.PIRATE ? PirateCoves.MAX_SPREAD + 1 : RaisedCamps.SEED_SPREAD;
		return RaisedCamps.seedGround(level, at, span, spread);
	}

	private static boolean wet(Holder<Biome> biome) {
		return biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_DEEP_OCEAN) || biome.is(BiomeTags.IS_RIVER);
	}

	/** Open sea by the seed within a short row of {@code at} (as {@link PirateCoves#land} wants it once made). */
	private static boolean seaNear(ServerLevel level, BlockPos at) {
		int r = 24;
		int[][] round = {{r, 0}, {-r, 0}, {0, r}, {0, -r}, {r, r}, {-r, -r}, {r, -r}, {-r, r}};
		for (int[] d : round) {
			Holder<Biome> b = biomeAt(level, at.getX() + d[0], at.getZ() + d[1]);
			if (b.is(BiomeTags.IS_OCEAN) || b.is(BiomeTags.IS_DEEP_OCEAN)) {
				return true;
			}
		}
		return false;
	}

	/** The biome the seed gives column {@code x, z} at sea level (nothing made to read it). */
	static Holder<Biome> biomeAt(ServerLevel level, int x, int z) {
		Stacked.Ground ground = Stacked.overworldGround(level);
		return ground.generator().getBiomeSource().createUncachedResolver(ground.randomState()).getNoiseBiome(QuartPos.fromBlock(x),
			QuartPos.fromBlock(ground.generator().getSeaLevel()), QuartPos.fromBlock(z));
	}

	/** Distance over the ground (squared) between two Overworld columns, their heights left out. */
	static double flat(BlockPos a, BlockPos b) {
		double dx = a.getX() - b.getX(), dz = a.getZ() - b.getZ();
		return dx * dx + dz * dz;
	}

	static boolean done(MinecraftServer server, String key) {
		return Factions.level(server).getAttachedOrElse(DONE, List.of()).contains(key);
	}

	static void markDone(MinecraftServer server, String key) {
		ServerLevel level = Factions.level(server);
		List<String> done = new ArrayList<>(level.getAttachedOrElse(DONE, List.of()));
		if (!done.contains(key)) {
			done.add(key);
			level.setAttached(DONE, List.copyOf(done));
		}
	}

	/**
	 * (Andy's s1) The untried site of camp kind {@code camp} nearest {@code from} within {@code squares} squares each way, fit
	 * by the seed and clear of the settlements and camps standing now ({@link RaisedCamps#free}); null if none.
	 */
	static @Nullable Site nearestFree(ServerLevel level, String camp, BlockPos from, int squares) {
		Kind kind = Kind.of(camp);
		if (kind == null) {
			return null;
		}
		MinecraftServer server = level.getServer();
		int rx0 = Math.floorDiv(from.getX() >> 4, SPACING), rz0 = Math.floorDiv(from.getZ() >> 4, SPACING);
		Site best = null;
		double bestD = Double.MAX_VALUE;
		for (int rx = rx0 - squares; rx <= rx0 + squares; rx++) {
			for (int rz = rz0 - squares; rz <= rz0 + squares; rz++) {
				Site s = site(level, kind, rx, rz);
				double d = flat(s.at(), from);
				if (d >= bestD || done(server, s.key()) || !seedFits(level, s) || !RaisedCamps.free(server, level, s.at())) {
					continue;
				}
				best = s;
				bestD = d;
			}
		}
		return best;
	}

	/**
	 * A village within {@link #BELL_CLEAR} of {@code at}: one the seed places there ({@link Scout}, nothing made), or a
	 * village's bell in the loaded land (a village that isn't a settlement yet, {@link RaisedCamps#free} has the rest).
	 */
	private static boolean villageNear(ServerLevel level, BlockPos at) {
		BlockPos village = Scout.nearest(level, net.minecraft.tags.StructureTags.VILLAGE, at, 1, chunk -> farFrom(chunk, at), null);
		if (village != null && flat(village, at) < (double)BELL_CLEAR * BELL_CLEAR) {
			return true;
		}
		return bellNear(level, at);
	}

	/**
	 * Whether a village start chunk near enough {@code at} to count ({@link #villageNear}) isn't made yet: its structure
	 * starts are asked for in the background ({@link PoolPick#starts}), and the site waits for them. Foreseeing such a
	 * village instead lays it out whole on the server thread: 10 s raising the barbarian camp Skarrot on the Deck (2026-12-20).
	 */
	private static boolean villageStartsOwed(ServerLevel level, BlockPos at) {
		List<ChunkPos> unmade = new ArrayList<>();
		Scout.nearest(level, net.minecraft.tags.StructureTags.VILLAGE, at, 1, chunk -> farFrom(chunk, at), unmade);
		for (ChunkPos chunk : unmade) {
			if (ASKED.add(chunk.pack())) {
				PoolPick.starts(level, chunk);
			}
		}
		return !unmade.isEmpty();
	}

	/** A village starting in {@code chunk} would be too far from {@code at} to count for {@link #villageNear}. */
	private static boolean farFrom(ChunkPos chunk, BlockPos at) {
		double reach = BELL_CLEAR + 16.0;
		return flat(new BlockPos(chunk.getMiddleBlockX(), 0, chunk.getMiddleBlockZ()), at) > reach * reach;
	}

	/** Village start chunks whose starts were asked for this run (server thread only). */
	private static final Set<Long> ASKED = new HashSet<>();

	/** A village's bell within {@link #BELL_CLEAR} of {@code at}, looked for in the loaded land only. */
	private static boolean bellNear(ServerLevel level, BlockPos at) {
		PoiManager poi = level.getPoiManager();
		double reach = (double)BELL_CLEAR * BELL_CLEAR;
		for (int cx = (at.getX() - BELL_CLEAR) >> 4; cx <= (at.getX() + BELL_CLEAR) >> 4; cx++) {
			for (int cz = (at.getZ() - BELL_CLEAR) >> 4; cz <= (at.getZ() + BELL_CLEAR) >> 4; cz++) {
				if (level.getChunkSource().getChunkNow(cx, cz) == null) {
					continue;
				}
				if (poi.getInChunk(holder -> holder.is(PoiTypes.MEETING), new ChunkPos(cx, cz), PoiManager.Occupancy.ANY)
					.anyMatch(record -> flat(record.getPos(), at) <= reach)) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * A camp of {@code kind} founded on the flattest spot at or round {@code site} (its land made), its gate toward
	 * {@code toward} (a kingdom's seat) or any way; null if the ground there wouldn't take one, or someone's land, a
	 * settlement or a village is too near ({@link RaisedCamps#free}, {@link #villageNear}).
	 */
	static @Nullable Faction found(ServerLevel level, String kind, BlockPos site, @Nullable BlockPos toward) {
		MinecraftServer server = level.getServer();
		if (villageNear(level, site)) {
			return null;
		}
		List<BlockPos> spots = new ArrayList<>();
		spots.add(site);
		for (int r = RaisedCamps.RAISE_STEP; r <= RaisedCamps.RAISE_REACH; r += RaisedCamps.RAISE_STEP) {
			for (int dx = -r; dx <= r; dx += RaisedCamps.RAISE_STEP) {
				for (int dz = -r; dz <= r; dz += RaisedCamps.RAISE_STEP) {
					if (Math.max(Math.abs(dx), Math.abs(dz)) == r) {
						spots.add(site.offset(dx, 0, dz));
					}
				}
			}
		}
		boolean pirate = PirateCoves.KIND.equals(kind);
		for (BlockPos at : spots) {
			if (!RaisedCamps.free(server, level, at) || pirate && !PirateCoves.land(level, at)) {
				continue;
			}
			int floor = floor(level, kind, at);
			if (floor == Integer.MIN_VALUE) {
				continue;
			}
			Direction gate = toward != null ? Direction.getApproximateNearest(toward.getX() - at.getX(), 0, toward.getZ() - at.getZ())
				: Direction.Plane.HORIZONTAL.getRandomDirection(level.getRandom());
			Faction camp = pirate ? PirateCoves.found(level, at, floor)
				: OrcCamps.KIND.equals(kind) ? OrcCamps.found(level, at, floor, gate)
				: GoblinVillages.KIND.equals(kind) ? GoblinVillages.found(level, at, floor, gate)
				: Camps.found(level, at, floor, gate);
			if (camp != null) {
				return Factions.get(server, camp.id());
			}
		}
		return null;
	}

	/** The floor a camp of {@code kind} would stand on round {@code at} ({@link Camps}' own reads), or {@link Integer#MIN_VALUE}. */
	private static int floor(ServerLevel level, String kind, BlockPos at) {
		if (OrcCamps.KIND.equals(kind)) {
			return IllagerBuildings.floor(level, at, OrcCamps.MAX_SPREAD, OrcBuildings.CLEAR_RADIUS);
		}
		if (GoblinVillages.KIND.equals(kind)) {
			return SwampGoblins.swamp(level, at) ? SwampGoblins.floor(level, at)
				: IllagerBuildings.floor(level, at, GoblinVillages.MAX_SPREAD, GoblinBuildings.CLEAR_RADIUS);
		}
		if (PirateCoves.KIND.equals(kind)) {
			return IllagerBuildings.floor(level, at, PirateCoves.MAX_SPREAD, PirateCoves.RADIUS);
		}
		return CampBuildings.floor(level, at, Camps.MAX_SPREAD);
	}
}
