package com.jaymospowers.compat;

import com.jaymospowers.JaymosPowers;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.popcraft.chunky.ChunkyProvider;
import org.popcraft.chunky.api.ChunkyAPI;

/**
 * Keeps Chunky's pre-generation (only on the server) going. Chunky doesn't carry a task on after a restart, so a minute
 * after start-up each world's saved task is continued, and a watchdog (below) kicks a task that stops making chunks.
 * <p>
 * It no longer pauses while anyone plays. That was Andy's rule from 2026-11-13 ("pause Chunky whenever a player is on",
 * after the Deck's 5 GB server ran out of memory with a pre-generation running while he explored). Andy, 2026-12-15,
 * picked "Yes, and give way to players" instead: every new world pre-generates by itself and keeps going while people
 * play, and Kingdoms' PregenPacing pauses it only while a player is waiting on land to load, and saves with a flush
 * every 2 minutes while it runs to keep memory flat (the server now has 8 GB). Paused the old way, a world's land was
 * only ever made while the server sat empty, so nothing was made ahead of a new world's first trips.
 * <p>
 * A pause only asks the task to stop; on the Steam Deck it can take 20 seconds or more to drain, and a continue sent
 * before that does nothing ({@code isRunning} still true). So every continue waits until {@code isRunning} is false.
 * <p>
 * After every restart on 2026-11-18 the task came up but never made a chunk (0 a second) until it was paused and
 * continued by hand. So with nobody on, a watchdog looks at Chunky's progress events: running but no event for
 * {@link #STALL_TICKS}, it pauses the task, waits for it to drain, and continues it, at most {@link #MAX_KICKS} times
 * in a row (a progress event starts the count again).
 */
public final class ChunkyCompat {
	private static final String MOD_ID = "chunky";
	/** How often (ticks) the state is looked at. */
	static final int CHECK_TICKS = 20;
	/** Ticks after start-up before Chunky is first told to continue (the worlds are still settling before that). */
	static final int START_WAIT = 60 * 20;
	/** Ticks of running with no progress event before the watchdog kicks the task. */
	static final int STALL_TICKS = 60 * 20;
	/** Kicks in a row, without a progress event between, before the watchdog gives up. */
	static final int MAX_KICKS = 3;
	/** Ticks a kick's pause is waited on before that attempt is dropped. */
	static final int DRAIN_LIMIT_TICKS = 3 * 60 * 20;

	/** Whether this run has passed {@link #START_WAIT} yet. */
	private static boolean started;
	/** A continue is wanted as soon as the task has drained (start-up). */
	private static boolean continueDue;
	/** Progress events seen, counted by Chunky's thread. */
	private static final AtomicLong progressEvents = new AtomicLong();
	private static long seenEvents;
	/** The tick of the last progress event, or of the task coming up. */
	private static int lastProgressTick;
	private static int kicks;
	/** The tick the watchdog paused the task at, or -1 when it is not waiting on a drain. */
	private static int kickPausedAt = -1;
	private static boolean listening, gaveUpLogged;

	private ChunkyCompat() {
	}

	public static void init() {
		if (!FabricLoader.getInstance().isModLoaded(MOD_ID)) {
			return;
		}
		ServerTickEvents.END_SERVER_TICK.register(ChunkyCompat::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			started = false;
			continueDue = false;
			seenEvents = 0;
			progressEvents.set(0);
			lastProgressTick = 0;
			kicks = 0;
			kickPausedAt = -1;
			gaveUpLogged = false;
		});
	}

	private static void tick(MinecraftServer server) {
		int ticks = server.getTickCount();
		if (ticks % CHECK_TICKS != 0 || !Api.ready()) {
			return;
		}
		Api.listen();
		List<String> worlds = new ArrayList<>();
		for (ServerLevel level : server.getAllLevels()) {
			worlds.add(level.dimension().identifier().toString());
		}
		boolean running = Api.anyRunning(worlds);

		long events = progressEvents.get();
		if (events != seenEvents || !running) {
			if (events != seenEvents) {
				kicks = 0;
				gaveUpLogged = false;
			}
			seenEvents = events;
			lastProgressTick = ticks;
		}

		if (!started) {
			if (ticks < START_WAIT) {
				return;
			}
			started = true;
			// (a task already running then was just started by Kingdoms' PregenPacing for a new world: nothing to continue,
			// and a continue left waiting would undo PregenPacing's pause later)
			continueDue = !running;
		}
		if (continueDue && !running) {
			continueDue = false;
			log("Server up", "continue", Api.resume(worlds));
			lastProgressTick = ticks;
		} else if (kickPausedAt >= 0) {
			// (the watchdog's pause is still draining: the continue waits for it)
			if (!running) {
				kickPausedAt = -1;
				log("Watchdog", "continue", Api.resume(worlds));
				lastProgressTick = ticks;
			} else if (ticks - kickPausedAt >= DRAIN_LIMIT_TICKS) {
				kickPausedAt = -1;
				// (continued as soon as it does stop, so a slow drain on the last kick doesn't leave it paused)
				continueDue = true;
				JaymosPowers.LOGGER.warn("Chunky is still draining {} s after the watchdog paused it", DRAIN_LIMIT_TICKS / 20);
			}
		} else if (!continueDue && running && ticks - lastProgressTick >= STALL_TICKS) {
			if (kicks >= MAX_KICKS) {
				if (!gaveUpLogged) {
					gaveUpLogged = true;
					JaymosPowers.LOGGER.warn("Chunky made no progress after {} pause and continue kicks; leaving it", MAX_KICKS);
				}
				return;
			}
			kicks++;
			kickPausedAt = ticks;
			log("Chunky made no progress for " + STALL_TICKS / 20 + " s", "pause", Api.pause(worlds));
		}
	}

	private static void log(String why, String what, int worlds) {
		JaymosPowers.LOGGER.info("{}: Chunky {} sent to {} world(s)", why, what, worlds);
	}

	/** The only place Chunky's classes are named, so nothing loads them while Chunky is absent. */
	private static final class Api {
		static boolean ready() {
			try {
				return ChunkyProvider.get() != null;
			} catch (IllegalStateException e) {
				// (Chunky's provider throws while it isn't loaded, before its server start and after its stop)
				return false;
			}
		}

		static void listen() {
			if (!listening) {
				listening = true;
				ChunkyProvider.get().getApi().onGenerationProgress(event -> progressEvents.incrementAndGet());
			}
		}

		static boolean anyRunning(List<String> worlds) {
			ChunkyAPI api = ChunkyProvider.get().getApi();
			for (String world : worlds) {
				if (api.isRunning(world)) {
					return true;
				}
			}
			return false;
		}

		/** Pauses the tasks that are running; the count is how many were. */
		static int pause(List<String> worlds) {
			ChunkyAPI api = ChunkyProvider.get().getApi();
			int n = 0;
			for (String world : worlds) {
				if (api.isRunning(world) && api.pauseTask(world)) {
					n++;
				}
			}
			return n;
		}

		/** Continues each world's saved task; Chunky says no (quietly) where there is none. */
		static int resume(List<String> worlds) {
			ChunkyAPI api = ChunkyProvider.get().getApi();
			int n = 0;
			for (String world : worlds) {
				if (api.continueTask(world)) {
					n++;
				}
			}
			return n;
		}
	}
}
