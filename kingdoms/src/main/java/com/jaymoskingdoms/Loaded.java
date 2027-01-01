package com.jaymoskingdoms;

import java.util.Map;
import java.util.function.Predicate;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;

/**
 * Whether land is there to read without waiting. In 26.3 {@code Level.isLoaded} and {@code hasChunkAt} are also true of a
 * chunk that is only scheduled (its holder at the full ticket level) and still being made; reading it then waits on the
 * server thread for it to generate, and on the Steam Deck that ran past the 60 s watchdog again and again (crashes
 * 2026-11-13, worst round fresh land such as Mohknee's). On a server level these answer only for a chunk that is made and
 * loaded; anywhere else (the client, world generation) they're the game's own checks, unchanged.
 * Ask on the server thread: from any other, a server level's answer is always no.
 */
public final class Loaded {
	private Loaded() {
	}

	/** {@code pos}'s chunk is made and loaded (a server level), else {@code level}'s own isLoaded / hasChunkAt. */
	public static boolean made(LevelReader level, BlockPos pos) {
		if (level instanceof ServerLevel server) {
			return server.isInValidBounds(pos) && server.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
		}
		return level instanceof Level plain ? plain.isLoaded(pos) : level.hasChunkAt(pos);
	}

	/** The block column {@code x, z}'s chunk is made and loaded (a server level), else {@code level}'s own hasChunkAt. */
	public static boolean made(LevelReader level, int x, int z) {
		if (level instanceof ServerLevel server) {
			return server.getChunkSource().getChunkNow(x >> 4, z >> 4) != null;
		}
		return level.hasChunkAt(x, z);
	}

	/**
	 * The land {@code who} stands on is made and loaded. Someone just carried a long way (a teleport, a portal) is over land
	 * still being made for a while, and every tick's look at the ground they're on then held the whole server still for it:
	 * a check that goes round the players passes over them until their land is there.
	 */
	public static boolean under(Entity who) {
		return made(who.level(), who.getBlockX(), who.getBlockZ());
	}

	/**
	 * Every chunk under the block columns {@code minX..maxX, minZ..maxZ} is made and loaded (a server level), else
	 * {@code level}'s own hasChunksAt. Use it in place of hasChunksAt, which in 26.3 is also true of chunks only scheduled.
	 */
	public static boolean made(LevelReader level, int minX, int minZ, int maxX, int maxZ) {
		if (level instanceof ServerLevel server) {
			for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
				for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
					if (server.getChunkSource().getChunkNow(cx, cz) == null) {
						return false;
					}
				}
			}
			return true;
		}
		return level.hasChunksAt(minX, minZ, maxX, maxZ);
	}

	/**
	 * Some chunk under the block columns {@code minX..maxX, minZ..maxZ} is on its way: held loaded (isLoaded is true of it)
	 * but not made yet. For a one-time look at land that should wait for it rather than miss it; a chunk with no ticket at
	 * all isn't on its way, so this can't hold anything back for good.
	 */
	public static boolean beingMade(ServerLevel level, int minX, int minZ, int maxX, int maxZ) {
		for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
			for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
				if (level.getChunkSource().hasChunk(cx, cz) && level.getChunkSource().getChunkNow(cx, cz) == null) {
					return true;
				}
			}
		}
		return false;
	}

	/** Holds a structure's first chunk loaded (made, not run) a little while: {@link #startsRead}. */
	private static final TicketType START = new TicketType(300L, TicketType.FLAG_LOADING);

	/**
	 * The first chunk of every structure that reaches into the loaded land within {@code radius} chunks of {@code at} is
	 * loaded, so that land's buildings can be read without a wait. Any that isn't is asked for, off the server thread: false,
	 * and another try a little later finds it there. A structure starts up to 8 chunks from land it reaches into, so having
	 * the land itself doesn't settle it.
	 */
	public static boolean startsRead(ServerLevel level, BlockPos at, int radius) {
		ChunkPos centre = ChunkPos.containing(at);
		LongSet missing = new LongOpenHashSet();
		for (int dx = -radius; dx <= radius; dx++) {
			for (int dz = -radius; dz <= radius; dz++) {
				LevelChunk here = level.getChunkSource().getChunkNow(centre.x() + dx, centre.z() + dz);
				if (here == null) {
					continue;
				}
				for (LongSet starts : here.getAllReferences().values()) {
					for (long ref : starts) {
						if (level.getChunkSource().getChunkNow(ChunkPos.getX(ref), ChunkPos.getZ(ref)) == null) {
							missing.add(ref);
						}
					}
				}
			}
		}
		for (long ref : missing) {
			level.getChunkSource().addTicketWithRadius(START, ChunkPos.unpack(ref), 0);
		}
		return missing.isEmpty();
	}

	/** {@link #made(LevelReader, int, int, int, int)} over the columns between {@code a} and {@code b} (heights unused). */
	public static boolean made(LevelReader level, BlockPos a, BlockPos b) {
		return made(level, Math.min(a.getX(), b.getX()), Math.min(a.getZ(), b.getZ()), Math.max(a.getX(), b.getX()), Math.max(a.getZ(), b.getZ()));
	}

	/**
	 * {@code level.getHeightmapPos(type, pos)} when {@code pos}'s chunk is made and loaded; else {@code pos} itself, unread
	 * (a {@link #made} check on it after then turns it down), so finding the ground never waits on land being made.
	 */
	public static BlockPos top(LevelReader level, Heightmap.Types type, BlockPos pos) {
		return made(level, pos) ? level.getHeightmapPos(type, pos) : pos;
	}

	/**
	 * The structure with a piece at {@code pos} that {@code which} accepts, read only from chunks made and loaded; else
	 * {@link StructureStart#INVALID_START}. StructureManager.getStructureWithPieceAt fetches the chunk each structure
	 * referenced here starts in, loading or even making it on the server thread, which froze the Deck's server past the
	 * 60 s watchdog (2026-12-02: Provenance, asked about a crow's loot far from anyone). A structure whose start chunk
	 * isn't loaded is missed instead.
	 */
	public static StructureStart structureWithPieceAt(ServerLevel level, BlockPos pos, Predicate<Holder<Structure>> which) {
		LevelChunk here = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
		if (here == null || !level.isInValidBounds(pos)) {
			return StructureStart.INVALID_START;
		}
		Registry<Structure> registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		for (Map.Entry<Structure, LongSet> e : here.getAllReferences().entrySet()) {
			if (!which.test(registry.wrapAsHolder(e.getKey()))) {
				continue;
			}
			for (long ref : e.getValue()) {
				ChunkPos from = ChunkPos.unpack(ref);
				LevelChunk origin = level.getChunkSource().getChunkNow(from.x(), from.z());
				StructureStart start = origin == null ? null : origin.getStartForStructure(e.getKey());
				if (start != null && start.isValid() && level.structureManager().structureHasPieceAt(pos, start)) {
					return start;
				}
			}
		}
		return StructureStart.INVALID_START;
	}

	/**
	 * Every structure with a piece at {@code pos}, each with its start, read only from chunks made and loaded: what
	 * StructureManager.getAllStructuresAt and getStructureWithPieceAt give together, in the order of {@code pos}'s chunk's
	 * references. Those vanilla calls get that chunk and each structure's start chunk with getChunk, loading or making them
	 * on the server thread. Empty when {@code pos}'s chunk isn't loaded; a structure whose start chunk isn't loaded is missed.
	 */
	public static Map<Structure, StructureStart> structuresWithPieceAt(ServerLevel level, BlockPos pos) {
		LevelChunk here = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
		if (here == null || !level.isInValidBounds(pos)) {
			return Map.of();
		}
		Map<Structure, StructureStart> found = new java.util.LinkedHashMap<>();
		for (Map.Entry<Structure, LongSet> e : here.getAllReferences().entrySet()) {
			for (long ref : e.getValue()) {
				ChunkPos from = ChunkPos.unpack(ref);
				LevelChunk origin = level.getChunkSource().getChunkNow(from.x(), from.z());
				StructureStart start = origin == null ? null : origin.getStartForStructure(e.getKey());
				if (start != null && start.isValid() && level.structureManager().structureHasPieceAt(pos, start)) {
					found.put(e.getKey(), start);
					break;
				}
			}
		}
		return found;
	}

	/**
	 * StructureManager.startsForStructure over chunks made and loaded only: the structures {@code which} accepts that
	 * reach the chunk at {@code chunkX, chunkZ} (its references), from start chunks that are loaded. The vanilla call gets
	 * that chunk and every start chunk it references with getChunk, loading or making them on the server thread. Empty
	 * when the chunk isn't loaded; a start whose chunk isn't loaded is missed.
	 */
	public static java.util.List<StructureStart> startsForStructure(ServerLevel level, int chunkX, int chunkZ, Predicate<Structure> which) {
		LevelChunk here = level.getChunkSource().getChunkNow(chunkX, chunkZ);
		if (here == null) {
			return java.util.List.of();
		}
		java.util.List<StructureStart> found = new java.util.ArrayList<>();
		for (Map.Entry<Structure, LongSet> e : here.getAllReferences().entrySet()) {
			if (!which.test(e.getKey())) {
				continue;
			}
			for (long ref : e.getValue()) {
				ChunkPos from = ChunkPos.unpack(ref);
				LevelChunk origin = level.getChunkSource().getChunkNow(from.x(), from.z());
				StructureStart start = origin == null ? null : origin.getStartForStructure(e.getKey());
				if (start != null && start.isValid()) {
					found.add(start);
				}
			}
		}
		return found;
	}

	/**
	 * StructureManager.getStructureAt over chunks made and loaded only: the structure {@code which} accepts whose bounds
	 * hold {@code pos}, else {@link StructureStart#INVALID_START} (also when its chunks aren't loaded).
	 */
	public static StructureStart structureAt(ServerLevel level, BlockPos pos, Predicate<Holder<Structure>> which) {
		Registry<Structure> registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		for (StructureStart start : startsForStructure(level, pos.getX() >> 4, pos.getZ() >> 4, s -> which.test(registry.wrapAsHolder(s)))) {
			if (start.getBoundingBox().isInside(pos)) {
				return start;
			}
		}
		return StructureStart.INVALID_START;
	}

	/**
	 * The biome at {@code pos}, as {@code level.getBiome} gives it, but without loading or making any chunk: read from the
	 * chunks when every one its answer looks at is made and loaded, else worked out by the level's generator through the
	 * same blending between biome cells. {@code level.getBiome} on a chunk that isn't loaded loads it on the server thread,
	 * and while land was being made elsewhere that waited past the 60 s watchdog on the Deck (the town waking reading
	 * every kingdom's land, which also held up players joining).
	 */
	public static Holder<Biome> biome(ServerLevel level, BlockPos pos) {
		// (getBiome blends the biome cells round pos - 2 and the next ones on: within 8 blocks either way)
		if (made(level, pos.getX() - 8, pos.getZ() - 8, pos.getX() + 8, pos.getZ() + 8)) {
			return level.getBiome(pos);
		}
		return level.getBiomeManager().withDifferentSource(level.uncachedBiomeResolver()).getBiome(pos);
	}

	/**
	 * Whether every chunk within {@code radius} blocks of {@code pos} is made and loaded, so a search of its points of
	 * interest (PoiManager: job sites, beds, bells) reads only what's already in memory. For a chunk not loaded the
	 * PoiManager reads its sections from disk and waits for them on the server thread; with the worldgen threads busy that
	 * waited past the watchdog (Deck crash 2026-12-03 22:30, a villager looking for a job site).
	 */
	public static boolean poiReady(ServerLevel level, BlockPos pos, int radius) {
		// (the square of chunks PoiManager.getInSquare reads: pos's chunk and floorDiv(radius, 16) + 1 more each way)
		int cx = pos.getX() >> 4, cz = pos.getZ() >> 4, n = Math.floorDiv(radius, 16) + 1;
		for (int x = cx - n; x <= cx + n; x++) {
			for (int z = cz - n; z <= cz + n; z++) {
				if (level.getChunkSource().getChunkNow(x, z) == null) {
					return false;
				}
			}
		}
		return true;
	}
}
