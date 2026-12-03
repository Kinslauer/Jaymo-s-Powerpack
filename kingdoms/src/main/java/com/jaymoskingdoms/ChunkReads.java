package com.jaymoskingdoms;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;
import org.jspecify.annotations.Nullable;

/**
 * A time limit on vanilla's structure check reading a chunk's saved data on the server thread
 * ({@code StructureCheckReadMixin}). StructureCheck.tryLoadFromStorage waits for that read with an untimed join; with
 * c2me's workers busy making land the read sat in the queue for 90 s and the server's watchdog ended it (Deck,
 * 2026-12-02 21:54: Scout's search for the start of a life story, from a player's packet). Every structure search goes
 * through that check: Scout in Kingdoms and Powers, the explorer maps, /locate.
 * <p>
 * A read that doesn't come back in time ends as a failed read does in vanilla: the check answers CHUNK_LOAD_NEEDED ("one
 * could start here"), caches nothing, and Scout's prediction ({@link PoolPick}) decides. Then reads are skipped for
 * {@link #JAMMED_FOR_MS}, and once the server thread has waited {@link #TICK_BUDGET_MS} on reads in one tick, for the
 * rest of that tick. Reads from other threads wait as vanilla's do.
 */
public final class ChunkReads {
	/** The longest (ms) the server thread waits for one chunk's saved data. */
	private static final long READ_WAIT_MS = 500L;
	/** The longest (ms) the server thread waits on such reads in one tick, all together. */
	private static final long TICK_BUDGET_MS = 1000L;
	/** After a read runs out of time, how long (ms) the server thread doesn't read at all: the read queue is jammed. */
	private static final long JAMMED_FOR_MS = 30_000L;

	private static volatile @Nullable MinecraftServer server;
	/** Until when (System.currentTimeMillis) the server thread skips reads. */
	private static long jammedUntil;
	private static int budgetTick = -1;
	private static long budgetLeft = TICK_BUDGET_MS;

	private ChunkReads() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTING.register(s -> {
			server = s;
			jammedUntil = 0L;
			budgetTick = -1;
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(s -> server = null);
	}

	private static boolean onServerThread() {
		MinecraftServer s = server;
		return s != null && s.isSameThread();
	}

	/** The time (ms) the server thread may still wait this tick, 0 while reads are jammed. Call on the server thread only. */
	private static long left() {
		if (System.currentTimeMillis() < jammedUntil) {
			return 0L;
		}
		MinecraftServer s = server;
		int tick = s == null ? -1 : s.getTickCount();
		if (tick != budgetTick) {
			budgetTick = tick;
			budgetLeft = TICK_BUDGET_MS;
		}
		return budgetLeft;
	}

	/** Whether the server thread should not read a chunk's saved data now (reads jammed, or this tick's wait spent). */
	public static boolean skip() {
		return onServerThread() && left() <= 0L;
	}

	/**
	 * {@code read}'s join, with a time limit on the server thread. Out of time, it throws as a failed read does, which
	 * the check catches.
	 */
	public static <T> T await(CompletableFuture<T> read, Function<CompletableFuture<T>, T> join) {
		if (!onServerThread()) {
			return join.apply(read);
		}
		long wait = Math.min(READ_WAIT_MS, left());
		long start = System.currentTimeMillis();
		try {
			return read.get(Math.max(wait, 1L), TimeUnit.MILLISECONDS);
		} catch (TimeoutException e) {
			if (wait >= READ_WAIT_MS) {
				jammedUntil = System.currentTimeMillis() + JAMMED_FOR_MS;
				JaymosKingdoms.LOGGER.warn("A chunk's saved data took over {} ms to read: the server thread skips such reads for {} s, and structure searches take the prediction",
					READ_WAIT_MS, JAMMED_FOR_MS / 1000);
			}
			throw new CompletionException(e);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new CompletionException(e);
		} catch (ExecutionException e) {
			throw new CompletionException(e.getCause());
		} finally {
			budgetLeft -= System.currentTimeMillis() - start;
		}
	}
}
