package com.jaymoskingdoms;

import java.util.concurrent.TimeUnit;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/**
 * Whether the server thread is held up, however it is waiting: Country Roads lets its held chunk workers go then
 * ({@code RoadGateStallMixin}).
 *
 * <p>Country Roads parks a chunk worker on each new chunk's structure starts until the roads near it are planned
 * ({@code RoadGate.awaitOrRelease}), and lets it go only when it has heard that the server thread has waited two seconds on
 * a chunk. It hears that only from {@code ServerChunkCache.getChunk}, and only in a world with roads. Twice on the Deck
 * (2026-12-06) the server thread waited otherwise while every chunk worker sat parked on overworld chunks, so the chunk it
 * waited for could never be made and the watchdog stopped the server after 60 s:
 * <ul>
 * <li>a player standing in Deep Space ({@code getChunk} on a {@code jaymospowers:deep_space} chunk, a world without roads);</li>
 * <li>a player joining ({@code PrepareSpawnTask$Ready.spawn} waiting for the entities round their spawn).</li>
 * </ul>
 *
 * <p>So this asks what the server's own watchdog asks: how late the next tick is ({@link MinecraftServer#getNextTickTime}).
 * Late by Country Roads' cap (two seconds), the server thread is waiting on something, and held workers go.
 */
public final class CountryRoadsStall {
	/** Country Roads' own cap ({@code RoadGate.CAP_MS}, 2000 ms unless set by {@code -Dcountryroads.waitCapMs}). */
	private static final long CAP_NANOS = TimeUnit.MILLISECONDS.toNanos(Long.getLong("countryroads.waitCapMs", 2000L));
	private static volatile @Nullable MinecraftServer server;

	private CountryRoadsStall() {
	}

	/** The server Country Roads works for, from its {@code serverStarting}; null from its {@code serverStopping}. */
	public static void server(@Nullable MinecraftServer running) {
		server = running;
	}

	/** Whether the server thread is two seconds or more behind its next tick: waiting on something, whatever it is. */
	public static boolean heldUp() {
		MinecraftServer running = server;
		// not before the first tick: till then the next tick's time isn't kept
		if (CAP_NANOS <= 0L || running == null || !running.isRunning() || running.getTickCount() <= 0) {
			return false;
		}
		return Util.getNanos() - running.getNextTickTime() >= CAP_NANOS;
	}
}
