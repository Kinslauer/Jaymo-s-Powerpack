package com.jaymospowers.core;

import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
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
	 * {@code pos}'s chunk and the first chunk of every structure that reaches into it are loaded, so asking the
	 * StructureManager about {@code pos} reads no chunk that isn't there.
	 */
	public static boolean structureStarts(ServerLevel level, BlockPos pos) {
		LevelChunk here = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
		if (here == null) {
			return false;
		}
		for (LongSet starts : here.getAllReferences().values()) {
			for (long ref : starts) {
				if (level.getChunkSource().getChunkNow(ChunkPos.getX(ref), ChunkPos.getZ(ref)) == null) {
					return false;
				}
			}
		}
		return true;
	}

	/**
	 * StructureManager.getStructureWithPieceAt over chunks made and loaded only: the start of a structure {@code which}
	 * accepts with a piece at {@code pos}. The vanilla call gets {@code pos}'s chunk and every start chunk it references
	 * with getChunk, which loads or makes them on the server thread. INVALID_START when {@code pos}'s chunk isn't loaded;
	 * a structure whose start chunk isn't loaded is missed.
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
}
