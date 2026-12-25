package com.jaymoskingdoms;

import com.jaymoskingdoms.mixin.ChunkMapUnloadsInvoker;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.Nullable;
import org.popcraft.chunky.ChunkyProvider;
import org.popcraft.chunky.api.ChunkyAPI;

/**
 * How Chunky's pre-generation shares the server with players (Andy's Calcite picks, 2026-12-11; ideas from Calcite, the
 * from-scratch server, whose own pregen does both).
 * <ul>
 * <li><b>Players first.</b> While any player is waiting on new land (a chunk inside their view distance, short of its
 * last {@link #VIEW_EDGE} rings, isn't loaded yet), every running Chunky task is paused, so the workers make that
 * player's land first. Once nobody has waited for {@link #RESUME_AFTER_TICKS}, the tasks this class paused carry on. A
 * task someone paused by hand is left alone. (Andy, 2026-12-22, on a fresh Deck world: "why didn't Chunky disable while
 * I was loading new chunks?" It only looked 2 chunks round each player, land that's always loaded by the time you walk
 * onto it, so the land coming in at the edge of the view never paused it.)</li>
 * <li><b>Every world pre-generates itself.</b> Once per world, {@link #START_AFTER_TICKS} after the server is up, a
 * square of {@link #RADIUS} blocks round the overworld's spawn is started (Andy, 2026-12-15, picking "Yes, and give way
 * to players": the Deck's logs showed no world since 2026-11-26 had any land made ahead, so a ship on new sea met a
 * hard edge of land still being made). {@link #MARKER} in the world folder says it was started, so a restart carries on
 * the saved task (Powers' ChunkyCompat continues it) instead of starting again. It runs while people play; the pause
 * above gives way to them.</li>
 * <li><b>Flat memory.</b> Calcite's benchmark found Fabric with Chunky put off unloading chunks while its ticks were
 * behind, its heap growing past 14 GB in under 7 minutes, and a {@code save-all flush} every 2 minutes held it at 3 to
 * 4.5 GB. On the Deck that flush froze the server 18 to 26 s each time, and on a new world (2026-12-18) one never ended:
 * a flush waits for every chunk still being made, and the watchdog shut the server after 180 s. So (Andy's pick, the
 * same day) every {@link #FLUSH_EVERY_TICKS} while a task runs, and only when nobody is on and the heap is past
 * {@link #HEAP_SHARE} of its most, the world is saved as an autosave saves it (chunks still being made are left for
 * later) and the chunk map is given {@link #UNLOAD_MILLIS} to unload what it has put off. Nothing waits on a chunk.
 * The restarted run held 4 of 6 GB without any flush.</li>
 * <li><b>Never out of memory.</b> The save and unload above helps, but nothing held Chunky back when it wasn't enough: on
 * 2026-12-24 a new world's heap stood at 80 to 95% for half an hour of pre-generation and then ran out, and the server
 * went down with nobody on. So once the heap stays past {@link #HEAP_FULL} for {@link #HEAP_WINDOW_NANOS}, garbage
 * collections and all, every running task is paused, and carries on when the heap has come down to {@link #HEAP_EASY}.
 * This holds whoever is on.</li>
 * </ul>
 * Chunky is optional: with it absent this does nothing, and its classes are only touched in {@link Api}.
 */
public final class PregenPacing {
	/**
	 * A player waits on new land while a chunk in their view isn't loaded, but for this many rings at its edge (the outer
	 * ring fills last as a matter of course, and would hold Chunky paused while nobody moves).
	 */
	static final int VIEW_EDGE = 1;
	/** Within this many chunks of a player, their land is always looked at, however short their view. */
	static final int LEAST_RADIUS = 2;
	/** How often (ticks) players and tasks are looked at. */
	static final int CHECK_EVERY_TICKS = 20;
	/** How long (ticks) nobody must have waited before the paused tasks carry on. */
	static final int RESUME_AFTER_TICKS = 100;
	/** How long (ticks) a paused task that won't carry on is tried again before it's given up on. */
	static final int GIVE_UP_AFTER_TICKS = 20 * 60;
	/** How often (ticks) the heap is looked at while a task runs, for a save and unload: Calcite's 2 minutes. */
	static final int FLUSH_EVERY_TICKS = 20 * 120;
	/** The share of the heap's most that must be in use before a save and unload is worth a pause. */
	static final double HEAP_SHARE = 0.75;
	/** How long (ms) the chunk map is given, each level, to unload the chunks it has put off. */
	static final long UNLOAD_MILLIS = 200;
	/** The share of the heap still in use after collections at which pre-generation is paused, well short of running out. */
	static final double HEAP_FULL = 0.80;
	/** The share of the heap in use at which it carries on: room enough that it doesn't pause again at once. */
	static final double HEAP_EASY = 0.60;
	/** How long the heap must stay past {@link #HEAP_FULL}: at Chunky's pace a collection comes every few seconds. */
	static final long HEAP_WINDOW_NANOS = 10_000_000_000L;
	/** The fewest looks at the heap in that time that count, for when ticks are far behind. */
	static final int HEAP_WINDOW_LOOKS = 3;

	/** Half-width (blocks) of the square made ahead round a new world's spawn. */
	static final int RADIUS = 3000;
	/**
	 * Ticks after start-up before a world's pre-generation is started: after the worlds settle, and before Powers'
	 * ChunkyCompat continues saved tasks (a minute in), so a task file left by an older world of the same name is
	 * replaced, not carried on.
	 */
	static final int START_AFTER_TICKS = 30 * 20;
	/** File in the world folder that says this world's pre-generation was started. */
	static final String MARKER = "jaymoskingdoms-pregen.txt";

	/** Whether this run has looked at starting the world's pre-generation yet. */
	private static boolean startLooked;
	/** The worlds whose tasks this class paused, with the tick each was paused at. */
	private static final Map<String, Integer> PAUSED = new HashMap<>();
	private static int lastWait = Integer.MIN_VALUE / 2;
	private static int lastFlush;
	private static final HeapBrake BRAKE = new HeapBrake();

	private PregenPacing() {
	}

	public static void register() {
		if (!FabricLoader.getInstance().isModLoaded("chunky")) {
			return;
		}
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			PAUSED.clear();
			startLooked = false;
			lastWait = Integer.MIN_VALUE / 2;
			lastFlush = server.getTickCount();
			BRAKE.release();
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
		if (!startLooked && now >= START_AFTER_TICKS) {
			startLooked = true;
			startOnce(server);
		}
		boolean waiting = anyoneWaiting(server);
		if (waiting) {
			lastWait = now;
		}
		boolean wasFull = BRAKE.full();
		boolean full = BRAKE.look(heapShare(), System.nanoTime());
		boolean running = false, braked = false;
		for (ServerLevel level : server.getAllLevels()) {
			String world = level.dimension().identifier().toString();
			if (!Api.running(world)) {
				continue;
			}
			if ((waiting || full) && Api.pause(world)) {
				if (PAUSED.putIfAbsent(world, now) == null) {
					if (full) {
						braked = true;
						JaymosKingdoms.LOGGER.info("Paused Chunky in {}: the heap stays over {}% full", world, Math.round(HEAP_FULL * 100));
					} else {
						JaymosKingdoms.LOGGER.info("Paused Chunky in {} while a player's land loads", world);
					}
				}
			} else {
				running = true;
			}
		}
		if (wasFull && !full) {
			// (a task that won't carry on is given up on a minute after it could have, not after it was paused)
			PAUSED.replaceAll((world, at) -> now);
		}
		if (!waiting && !full && now - lastWait >= RESUME_AFTER_TICKS && !PAUSED.isEmpty()) {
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
		if (braked && server.getPlayerList().getPlayerCount() == 0) {
			lighten(server);
		}
		if (!running) {
			lastFlush = now;
		} else if (now - lastFlush >= FLUSH_EVERY_TICKS) {
			lastFlush = now;
			if (server.getPlayerList().getPlayerCount() == 0 && heapShare() > HEAP_SHARE) {
				lighten(server);
			}
		}
	}

	/**
	 * Whether the heap is too full for more land to be made. How much is in use swings with every collection, so a look at
	 * it alone says little: only when its lowest over a while is high is it really full. Letting go needs one low look,
	 * since no less than what's in use can be really needed.
	 */
	static final class HeapBrake {
		private boolean full;
		private long since;
		/** Looks in a row that found the heap past {@link #HEAP_FULL}. */
		private int looks;

		boolean full() {
			return this.full;
		}

		void release() {
			this.full = false;
			this.looks = 0;
		}

		/** Takes a look at the heap ({@code share} of its most in use, at {@code nanos}); whether it's too full now. */
		boolean look(double share, long nanos) {
			if (this.full) {
				if (share <= HEAP_EASY) {
					release();
				}
			} else if (share < HEAP_FULL) {
				this.looks = 0;
			} else {
				if (this.looks++ == 0) {
					this.since = nanos;
				}
				this.full = this.looks >= HEAP_WINDOW_LOOKS && nanos - this.since >= HEAP_WINDOW_NANOS;
			}
			return this.full;
		}
	}

	/** How much of the heap's most is in use now. */
	private static double heapShare() {
		Runtime runtime = Runtime.getRuntime();
		long max = runtime.maxMemory();
		return max <= 0 || max == Long.MAX_VALUE ? 0.0 : (double) (runtime.totalMemory() - runtime.freeMemory()) / max;
	}

	/**
	 * Saves the world as an autosave does and lets each level unload what it has put off, for {@link #UNLOAD_MILLIS}.
	 * Not a flush: that waits on every chunk still being made, and one that never finished took the server down.
	 */
	private static void lighten(MinecraftServer server) {
		double before = heapShare();
		// (suppress the log lines, no flush, save even where saving is off)
		server.saveEverything(true, false, true);
		for (ServerLevel level : server.getAllLevels()) {
			long until = System.nanoTime() + UNLOAD_MILLIS * 1_000_000L;
			((ChunkMapUnloadsInvoker) level.getChunkSource().chunkMap).jaymoskingdoms$processUnloads(() -> System.nanoTime() < until);
		}
		JaymosKingdoms.LOGGER.info("Saved and unloaded while Chunky runs with nobody on: heap was {}% of its most", Math.round(before * 100));
	}

	/** Starts the overworld's pre-generation round its spawn, unless this world has had it started already. */
	private static void startOnce(MinecraftServer server) {
		Path marker = server.getWorldPath(LevelResource.ROOT).resolve(MARKER);
		if (Files.exists(marker)) {
			return;
		}
		ServerLevel overworld = server.overworld();
		String world = overworld.dimension().identifier().toString();
		BlockPos spawn = overworld.getRespawnData().pos();
		boolean started;
		if (Api.running(world)) {
			// (someone already started one by hand: that one stands)
			started = true;
			JaymosKingdoms.LOGGER.info("Chunky is already making {}; not starting another", world);
		} else {
			started = Api.start(world, spawn.getX() + 0.5, spawn.getZ() + 0.5, RADIUS);
			if (started) {
				JaymosKingdoms.LOGGER.info("Started Chunky in {}: {} blocks round spawn {}", world, RADIUS, spawn.toShortString());
			} else {
				JaymosKingdoms.LOGGER.warn("Chunky wouldn't start in {}; trying again next start-up", world);
			}
		}
		if (started) {
			try {
				Files.writeString(marker, "Chunky was started here: " + RADIUS + " blocks round " + spawn.toShortString() + "\n");
			} catch (IOException e) {
				JaymosKingdoms.LOGGER.warn("Couldn't write {}", marker, e);
			}
		}
	}

	/**
	 * Whether any player has a chunk in their view that isn't loaded yet: the view the server sends them chunks for (their
	 * own view distance, held to the server's), less its outer {@link #VIEW_EDGE} rings. Asked with getChunkNow, not
	 * hasChunk: hasChunk is already true for a chunk that has its ticket but is still being made, which is exactly the land
	 * a player waits on.
	 */
	private static boolean anyoneWaiting(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (waiting(player)) {
				return true;
			}
		}
		return false;
	}

	/** Whether {@code player} has a chunk in their view still to load. */
	static boolean waiting(ServerPlayer player) {
		ServerLevel level = player.level();
		ChunkPos at = player.chunkPosition();
		int view = player.getChunkTrackingView() instanceof ChunkTrackingView.Positioned positioned ? positioned.viewDistance()
			: Math.min(player.requestedViewDistance(), player.level().getServer().getPlayerList().getViewDistance());
		int reach = Math.max(LEAST_RADIUS, view - VIEW_EDGE);
		for (int dx = -reach; dx <= reach; dx++) {
			for (int dz = -reach; dz <= reach; dz++) {
				if (ChunkTrackingView.isInViewDistance(at.x(), at.z(), reach, at.x() + dx, at.z() + dz)
					&& level.getChunkSource().getChunkNow(at.x() + dx, at.z() + dz) == null) {
					return true;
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

		/** Starts a square task of {@code radius} blocks round the centre, made region by region from the middle out. */
		static boolean start(String world, double x, double z, double radius) {
			ChunkyAPI api = api();
			return api != null && api.startTask(world, "square", x, z, radius, radius, "region");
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
