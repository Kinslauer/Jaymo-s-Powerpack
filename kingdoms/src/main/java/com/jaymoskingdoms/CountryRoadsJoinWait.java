package com.jaymoskingdoms;

import io.github.profetgit.countryroads.plan.RoadGate;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

/**
 * A player joining waits on the chunks round their spawn, and Country Roads is told so, as it is when the server thread
 * waits on a chunk.
 *
 * <p>Country Roads holds each new chunk's structure starts (its wayside camps) and features (its road masks) until the roads
 * near it are planned, and lets them go only once the server has waited on chunks for two seconds ({@code RoadGate}'s cap).
 * It hears of that wait from {@code ServerChunkCache.getChunk} blocking the server thread. A joining player's spawn chunks
 * aren't waited on that way: vanilla's {@code PrepareSpawnTask} takes a ticket and looks at its future once a tick, so Country
 * Roads never heard of the wait and held the spawn land until every road round it was planned. On a new world on the Deck
 * that was the whole of "Preparing spawn area 16%": 8 minutes (2026-12-06, "Look Shots 1206": "Loading 0 chunks for player
 * spawn" at 10:31:52, "Time elapsed: 547108 ms" at 10:39:41, the last road plans logged at 10:39:37).
 *
 * <p>So while a join waits, each of its chunks has a Country Roads wait open ({@code RoadGate.waitBegin}), kept from one
 * tick to the next (Country Roads clears its waits at each tick's end; {@code RoadGateJoinMixin} skips that while a join
 * waits). After two seconds Country Roads lets the land round them go: it is made without its roads, which Country Roads
 * paints in once they are planned, and without a wayside camp. That is what it already does for any chunk the server
 * thread waits on.
 */
public final class CountryRoadsJoinWait {
	/** The chunks a join waits on: vanilla's {@code PrepareSpawnTask.PREPARE_CHUNK_RADIUS} round the spawn chunk. */
	private static final int RADIUS = 3;
	/** Country Roads ignores a wait older than this ({@code RoadGate.STALE_NANOS}); one never ended is dropped then. */
	private static final long STALE_NANOS = TimeUnit.MINUTES.toNanos(10L);
	/** The joins waiting on their chunks, by their waiting task (each its own, compared by identity). */
	private static final Map<Object, Waiting> WAITING = new ConcurrentHashMap<>();

	private CountryRoadsJoinWait() {
	}

	private record Waiting(ServerLevel level, ChunkPos center, long since) {
	}

	/** {@code task} waits on the chunks round {@code center}: Country Roads is told, once. */
	public static void waiting(Object task, ServerLevel level, ChunkPos center) {
		if (WAITING.putIfAbsent(task, new Waiting(level, center, System.nanoTime())) != null) {
			return;
		}
		for (int dx = -RADIUS; dx <= RADIUS; dx++) {
			for (int dz = -RADIUS; dz <= RADIUS; dz++) {
				RoadGate.waitBegin(level, center.x() + dx, center.z() + dz, true);
			}
		}
	}

	/** {@code task} waits no longer (its chunks are loaded, or the player left). */
	public static void done(Object task) {
		Waiting waiting = WAITING.remove(task);
		if (waiting == null) {
			return;
		}
		for (int dx = -RADIUS; dx <= RADIUS; dx++) {
			for (int dz = -RADIUS; dz <= RADIUS; dz++) {
				RoadGate.waitEnd(waiting.level(), waiting.center().x() + dx, waiting.center().z() + dz);
			}
		}
	}

	/** Whether a join is waiting, so Country Roads' waits are kept past this tick's end. */
	public static boolean holding() {
		if (WAITING.isEmpty()) {
			return false;
		}
		long now = System.nanoTime();
		WAITING.values().removeIf(waiting -> now - waiting.since() > STALE_NANOS);
		return !WAITING.isEmpty();
	}

	/** A server starting: no join from the last one waits. */
	public static void clear() {
		WAITING.clear();
	}
}
