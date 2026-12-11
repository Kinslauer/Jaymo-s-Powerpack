package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import org.jspecify.annotations.Nullable;
import org.popcraft.chunky.ChunkyProvider;
import org.popcraft.chunky.api.ChunkyAPI;

/**
 * How Chunky's pre-generation shares the server with players (Andy's Calcite picks, 2026-12-11; ideas from Calcite, the
 * from-scratch server, whose own pregen does both).
 * <ul>
 * <li><b>Players first.</b> While any player is waiting on new land (a chunk within {@link #WAIT_RADIUS} chunks of them
 * isn't loaded yet), every running Chunky task is paused, so the workers make that player's land first. Once nobody has
 * waited for {@link #RESUME_AFTER_TICKS}, the tasks this class paused carry on. A task someone paused by hand is left
 * alone.</li>
 * <li><b>Flat memory.</b> While a task runs, the world is saved with a flush every {@link #FLUSH_EVERY_TICKS}, as
 * {@code save-all flush} does. Calcite's benchmark found Fabric with Chunky put off unloading chunks while its ticks
 * were behind, its heap growing past 14 GB in under 7 minutes, and a flush every 2 minutes held it at 3 to 4.5 GB for
 * an 8% slower run. The Deck's server has a 5 GB heap.</li>
 * </ul>
 * Chunky is optional: with it absent this does nothing, and its classes are only touched in {@link Api}.
 */
public final class PregenPacing {
	/** A player waits on new land while a chunk this many chunks or fewer from theirs isn't loaded. */
	static final int WAIT_RADIUS = 2;
	/** How often (ticks) players and tasks are looked at. */
	static final int CHECK_EVERY_TICKS = 20;
	/** How long (ticks) nobody must have waited before the paused tasks carry on. */
	static final int RESUME_AFTER_TICKS = 100;
	/** How long (ticks) a paused task that won't carry on is tried again before it's given up on. */
	static final int GIVE_UP_AFTER_TICKS = 20 * 60;
	/** How often (ticks) the world is saved with a flush while a task runs: Calcite's 2 minutes. */
	static final int FLUSH_EVERY_TICKS = 20 * 120;

	/** The worlds whose tasks this class paused, with the tick each was paused at. */
	private static final Map<String, Integer> PAUSED = new HashMap<>();
	private static int lastWait = Integer.MIN_VALUE / 2;
	private static int lastFlush;

	private PregenPacing() {
	}

	public static void register() {
		if (!FabricLoader.getInstance().isModLoaded("chunky")) {
			return;
		}
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			PAUSED.clear();
			lastWait = Integer.MIN_VALUE / 2;
			lastFlush = server.getTickCount();
		});
		ServerTickEvents.END_SERVER_TICK.register(PregenPacing::tick);
	}

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		if (now % CHECK_EVERY_TICKS != 0) {
			return;
		}
		if (!Api.ready()) {
			return;
		}
		boolean waiting = anyoneWaiting(server);
		if (waiting) {
			lastWait = now;
		}
		boolean running = false;
		for (ServerLevel level : server.getAllLevels()) {
			String world = level.dimension().identifier().toString();
			if (!Api.running(world)) {
				continue;
			}
			if (waiting && Api.pause(world)) {
				PAUSED.putIfAbsent(world, now);
				JaymosKingdoms.LOGGER.info("Paused Chunky in {} while a player's land loads", world);
			} else {
				running = true;
			}
		}
		if (!waiting && now - lastWait >= RESUME_AFTER_TICKS && !PAUSED.isEmpty()) {
			PAUSED.entrySet().removeIf(e -> {
				// (false while the stopped task is still winding down: tried again next check)
				if (Api.resume(e.getKey())) {
					JaymosKingdoms.LOGGER.info("Chunky carries on in {}", e.getKey());
					return true;
				}
				// (still refused a minute after it could carry on: it finished or was cancelled meanwhile)
				return now - Math.max(e.getValue(), lastWait) - RESUME_AFTER_TICKS > GIVE_UP_AFTER_TICKS;
			});
		}
		if (!running) {
			lastFlush = now;
		} else if (now - lastFlush >= FLUSH_EVERY_TICKS) {
			lastFlush = now;
			// (as save-all flush: suppress the log lines, flush to disk, save even where saving is off)
			server.saveEverything(true, true, true);
		}
	}

	/** Whether any player has a chunk near them that isn't loaded yet. */
	private static boolean anyoneWaiting(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			ServerLevel level = player.level();
			ChunkPos at = player.chunkPosition();
			for (int dx = -WAIT_RADIUS; dx <= WAIT_RADIUS; dx++) {
				for (int dz = -WAIT_RADIUS; dz <= WAIT_RADIUS; dz++) {
					if (!level.getChunkSource().hasChunk(at.x() + dx, at.z() + dz)) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/** Chunky's API, kept apart so its classes load only when Chunky is installed. Worlds by Chunky's name for them. */
	private static final class Api {
		private Api() {
		}

		private static @Nullable ChunkyAPI api() {
			try {
				return ChunkyProvider.get().getApi();
			} catch (RuntimeException | LinkageError e) {
				// (Chunky not started yet, or a version without this API)
				return null;
			}
		}

		static boolean ready() {
			return api() != null;
		}

		static boolean running(String world) {
			ChunkyAPI api = api();
			return api != null && api.isRunning(world);
		}

		static boolean pause(String world) {
			ChunkyAPI api = api();
			return api != null && api.pauseTask(world);
		}

		static boolean resume(String world) {
			ChunkyAPI api = api();
			return api != null && api.continueTask(world);
		}
	}
}
