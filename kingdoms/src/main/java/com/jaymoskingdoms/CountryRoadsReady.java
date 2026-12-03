package com.jaymoskingdoms;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import org.jspecify.annotations.Nullable;

/**
 * Country Roads' "are the roads near this chunk planned yet?" ({@code RoadNetwork.plansReady}), answered without ever
 * holding up the thread that asks.
 *
 * <p>Country Roads holds each new chunk's structure starts (its wayside camps) and features (its road masks) until the
 * roads near it are planned, and asks whether they are on the chunk worker itself. The question looks cheap, but where the
 * villages of a 512-block region haven't been found yet it finds them there and then: every village spot in the region is
 * generated in full to see whether it stands ({@code VillageOracleRoadPoolMixin}, and Dynamic Waters works out the rivers
 * round each), minutes on the Deck. Every chunk worker ended up waiting on one such region, so no chunk could load at all,
 * and whatever the server thread needed next waited with them until the watchdog stopped the server: a respawn (Deck,
 * 2026-12-02: Respawn pressed, nothing for 56 s, then the crash; the player stayed dead) or a structure check.
 *
 * <p>Country Roads already lets a held chunk go once the server thread has waited on chunks for two seconds
 * ({@code RoadGate.awaitOrRelease}): the chunk is made without the camp, and its road masks come later. That only works
 * when the question returns, so here it is worked out on threads of its own, and the asker hears "not yet" until it is
 * known.
 */
public final class CountryRoadsReady {
	/** How long an asker waits for an answer worked out on the spot (ms): long enough for a region already found. */
	private static final long QUICK_MS = 20L;
	/** How many answers may wait unread before the read ones are cleared out. */
	private static final int KEEP = 4096;
	private static final AtomicInteger THREADS = new AtomicInteger();
	private static final ExecutorService POOL = Executors.newFixedThreadPool(4, task -> {
		Thread thread = new Thread(task, "Kingdoms-roads-ready-" + THREADS.incrementAndGet());
		thread.setDaemon(true);
		thread.setPriority(Thread.MIN_PRIORITY + 1);
		return thread;
	});
	/** True on this class's own threads, where the question is answered in full. */
	private static final ThreadLocal<Boolean> WORKING = ThreadLocal.withInitial(() -> Boolean.FALSE);
	private static final ConcurrentHashMap<Ask, CompletableFuture<Boolean>> ASKED = new ConcurrentHashMap<>();

	private CountryRoadsReady() {
	}

	/** One question: this network's roads within {@code radius} blocks of chunk {@code x, z}. */
	private record Ask(Object network, int x, int z, int radius) {
	}

	/**
	 * Whether {@code network}'s roads near chunk {@code x, z} are planned: false while that is still being worked out. Null
	 * on this class's own threads, where {@code check} (the question as Country Roads asks it) is to run as it is.
	 */
	public static @Nullable Boolean ask(Object network, int x, int z, int radius, BooleanSupplier check) {
		if (WORKING.get()) {
			return null;
		}
		Ask ask = new Ask(network, x, z, radius);
		CompletableFuture<Boolean> answer = ASKED.computeIfAbsent(ask, key -> CompletableFuture.supplyAsync(() -> {
			WORKING.set(Boolean.TRUE);
			try {
				return check.getAsBoolean();
			} finally {
				WORKING.set(Boolean.FALSE);
			}
		}, POOL));
		Boolean known;
		try {
			known = answer.get(QUICK_MS, TimeUnit.MILLISECONDS);
		} catch (TimeoutException e) {
			return Boolean.FALSE;
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return Boolean.FALSE;
		} catch (ExecutionException e) {
			JaymosKingdoms.LOGGER.debug("Country Roads couldn't tell whether the roads near {},{} are planned", x, z, e.getCause());
			known = Boolean.FALSE;
		}
		// read: the next asker asks again (a "not yet" may have become "yes", and a "yes" stays one)
		ASKED.remove(ask, answer);
		if (ASKED.size() > KEEP) {
			// answers nobody came back for (the chunk was let go meanwhile)
			ASKED.values().removeIf(CompletableFuture::isDone);
		}
		return known;
	}
}
