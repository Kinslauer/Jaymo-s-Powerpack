package com.jaymoskingdoms;

import com.jaymoskingdoms.mixin.ChunkMapUnloadsInvoker;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.Nullable;
import org.popcraft.chunky.Chunky;
import org.popcraft.chunky.ChunkyProvider;
import org.popcraft.chunky.GenerationTask;
import org.popcraft.chunky.Selection;
import org.popcraft.chunky.api.ChunkyAPI;
import org.popcraft.chunky.event.task.GenerationTaskFinishEvent;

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
 * <li><b>Every world pre-generates itself.</b> From {@link #START_AFTER_TICKS} after the server is up, the overworld is
 * made tile by tile, round where people are staying first and then out from spawn ({@link PregenPlan}, kept in
 * {@link #MARKER} in the world folder; a restart goes on with the next tile). It runs while people play (Andy,
 * 2026-12-15, picking "Yes, and give way to players"); the pause above gives way to them. A task somebody started by
 * hand is waited for, one they paused is left paused, and once they cancel one nothing more is started until the server
 * is next up. Nothing is started with less than {@link #DISK_LEFT} free on the disk.</li>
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
 * <li><b>Awake while the server sleeps.</b> A minute after the last player leaves, the game stops ticking, and with it
 * every end-of-tick handler, but Chunky goes on. So this is run from the top of the server's own tick
 * (PregenTickMixin), which still comes round then, and counts its own {@link #beat}: before, neither the memory check
 * nor the unloading above ever ran with nobody on, the very time they were written for.</li>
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

	/**
	 * Ticks after start-up before a world's pre-generation is started: after the worlds settle, and before Powers'
	 * ChunkyCompat continues saved tasks (a minute in), so a task file left by an older world of the same name is
	 * replaced, not carried on.
	 */
	static final int START_AFTER_TICKS = 30 * 20;
	/** File in the world folder that keeps what has been made ({@link PregenPlan}). */
	static final String MARKER = "jaymoskingdoms-pregen.txt";
	/** Someone who hasn't gone further than {@link #STAY_WITHIN} blocks for this long (ticks) is staying there. */
	static final int STAY_TICKS = 5 * 60 * 20;
	static final int STAY_WITHIN = 256;
	/** Half-width (blocks) of the one square every world was given before there were tiles. */
	static final int OLD_RADIUS = 3000;
	/** No tile is started with less than this (bytes) free on the world's disk; one is about 47 MB. */
	static final long DISK_LEFT = 15L << 30;

	/** How many times the server's tick has come round since start-up, asleep or not. */
	private static int beat;
	private static @Nullable PregenPlan plan;
	/** A task was cancelled by hand, or none can be started: nothing more is, until the server is next up. */
	private static boolean stopped;
	/** Something else paused a task (a person, or Powers' ChunkyCompat for a moment): theirs to carry on. */
	private static boolean paused;
	/** All of the plan was made when last asked: asked again once someone stays somewhere. */
	private static boolean allMade;
	/** Whether a task somebody started before the last restart has been looked for. */
	private static boolean savedLooked;
	private static boolean diskLow;
	/** Tasks that ended, told by Chunky's own threads. */
	private static final Queue<Ended> ENDED = new ConcurrentLinkedQueue<>();
	private static boolean listening;
	/** Where each player has been staying, and since which beat. */
	private static final Map<UUID, Stay> STAYS = new HashMap<>();
	/** The worlds whose tasks this class paused, with the tick each was paused at. */
	private static final Map<String, Integer> PAUSED = new HashMap<>();
	private static boolean started;
	private static int lastWait = Integer.MIN_VALUE / 2;
	private static int lastFlush;
	private static final HeapBrake BRAKE = new HeapBrake();

	/** A Chunky task that ended: its middle and half-width (blocks), and whether it ran out or was cancelled (else paused). */
	private record Ended(String world, double x, double z, double radius, boolean finished, boolean cancelled) {
	}

	private record Stay(PregenPlan.Place at, int since) {
	}

	private PregenPacing() {
	}

	public static void register() {
		if (!FabricLoader.getInstance().isModLoaded("chunky")) {
			return;
		}
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			PAUSED.clear();
			ENDED.clear();
			STAYS.clear();
			beat = 0;
			plan = null;
			stopped = paused = allMade = savedLooked = diskLow = false;
			lastWait = Integer.MIN_VALUE / 2;
			lastFlush = 0;
			BRAKE.release();
			started = true;
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> started = false);
	}

	/** Each time {@code server}'s tick comes round, asleep or not (PregenTickMixin). */
	public static void tick(MinecraftServer server) {
		if (!started) {
			return;
		}
		int now = ++beat;
		if (now % CHECK_EVERY_TICKS != 0) {
			return;
		}
		if (!Api.ready()) {
			return;
		}
		if (!listening) {
			listening = true;
			Api.listen();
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
		if (now >= START_AFTER_TICKS) {
			plan(server, now, !waiting && !full && now - lastWait >= RESUME_AFTER_TICKS);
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

	/** Notes what Chunky has finished and where people are staying, and starts the next tile when {@code free}. */
	private static void plan(MinecraftServer server, int now, boolean free) {
		Path file = server.getWorldPath(LevelResource.ROOT).resolve(MARKER);
		if (plan == null) {
			try {
				plan = PregenPlan.read(file);
			} catch (IOException e) {
				JaymosKingdoms.LOGGER.warn("Couldn't read {}; nothing is made ahead this time", file, e);
				plan = new PregenPlan();
				stopped = true;
			}
		}
		ServerLevel overworld = server.overworld();
		String world = overworld.dimension().identifier().toString();
		boolean changed = false;
		for (Ended ended; (ended = ENDED.poll()) != null;) {
			if (!ended.world().equals(world)) {
				continue;
			}
			if (ended.finished()) {
				// (it ran out before a pause asked of it took hold: nothing left to carry on)
				PAUSED.remove(world);
				PregenPlan.Tile tile = PregenPlan.Tile.at((int) Math.floor(ended.x()), (int) Math.floor(ended.z()));
				if (ended.radius() == PregenPlan.TILE / 2 && ended.x() == tile.midX() && ended.z() == tile.midZ()) {
					plan.made(tile);
					changed = true;
				}
			} else if (ended.cancelled()) {
				PAUSED.remove(world);
				stopped = true;
				JaymosKingdoms.LOGGER.info("Chunky was cancelled in {}: no more land is made ahead until the server is next up", world);
			} else if (!PAUSED.containsKey(world)) {
				paused = true;
			}
		}
		if (!plan.off() && stays(overworld, now)) {
			changed = true;
		}
		if (changed) {
			try {
				plan.write(file);
			} catch (IOException e) {
				JaymosKingdoms.LOGGER.warn("Couldn't write {}", file, e);
			}
		}
		if (Api.running(world)) {
			paused = false;
			savedLooked = true;
		} else if (free && !stopped && !paused && !allMade && !plan.off() && PAUSED.isEmpty() && room(file)) {
			if (!savedLooked) {
				savedLooked = true;
				if (Api.resumeByHand(world)) {
					JaymosKingdoms.LOGGER.info("Carrying on the Chunky task somebody started in {} first", world);
					return;
				}
			}
			BlockPos spawn = overworld.getRespawnData().pos();
			PregenPlan.Tile next = plan.next(new PregenPlan.Place(spawn.getX(), spawn.getZ()), overworld.players().stream()
				.map(p -> new PregenPlan.Place(p.getBlockX(), p.getBlockZ())).toList());
			if (next == null) {
				allMade = true;
				JaymosKingdoms.LOGGER.info("All the land to be made ahead in {} is made", world);
			} else if (!Api.start(world, next.midX(), next.midZ(), PregenPlan.TILE / 2)) {
				stopped = true;
				JaymosKingdoms.LOGGER.warn("Chunky wouldn't start in {}; trying again next start-up", world);
			}
		}
	}

	/** Looks at who is staying where in {@code overworld}; whether a new place was found, or an old one visited again. */
	private static boolean stays(ServerLevel overworld, int now) {
		boolean changed = false;
		STAYS.keySet().removeIf(id -> overworld.getPlayerByUUID(id) == null);
		for (ServerPlayer player : overworld.players()) {
			PregenPlan.Place at = new PregenPlan.Place(player.getBlockX(), player.getBlockZ());
			Stay stay = STAYS.get(player.getUUID());
			if (stay == null || Math.abs(at.x() - stay.at().x()) > STAY_WITHIN || Math.abs(at.z() - stay.at().z()) > STAY_WITHIN) {
				STAYS.put(player.getUUID(), new Stay(at, now));
			} else if (now - stay.since() == STAY_TICKS) {
				changed = true;
				if (plan.stay(stay.at())) {
					JaymosKingdoms.LOGGER.info("Making the land round {}, {} ahead: someone is staying there", stay.at().x(), stay.at().z());
				}
				allMade = false;
			}
		}
		return changed;
	}

	/** Whether the disk {@code file} is on has room for more land. */
	private static boolean room(Path file) {
		boolean low;
		try {
			low = Files.getFileStore(file.getParent()).getUsableSpace() < DISK_LEFT;
		} catch (IOException e) {
			return true;
		}
		if (low && !diskLow) {
			JaymosKingdoms.LOGGER.warn("Less than {} GB free on the world's disk: no more land is made ahead until there is", DISK_LEFT >> 30);
		}
		diskLow = low;
		return !low;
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

		/** Has every task that ends tell {@link #ENDED}, from Chunky's own threads. */
		static void listen() {
			ChunkyProvider.get().getEventBus().subscribe(GenerationTaskFinishEvent.class, e -> {
				GenerationTask task = e.generationTask();
				Selection land = task.getSelection();
				// (Chunky marks one that ran out as cancelled too, so its saved file isn't carried on)
				boolean over = task.isCancelled(), left = task.getChunkIterator().hasNext();
				ENDED.add(new Ended(land.world().getName(), land.centerX(), land.centerZ(), land.radiusX(), over && !left, over && left));
			});
		}

		static boolean pause(String world) {
			ChunkyAPI api = api();
			return api != null && api.pauseTask(world);
		}

		/** Carries on the task saved for {@code world} if a person started it: one that isn't a tile, or the old square. */
		static boolean resumeByHand(String world) {
			Chunky chunky = ChunkyProvider.get();
			return chunky.getServer().getWorld(world).flatMap(chunky.getTaskLoader()::loadTask)
				.filter(task -> !task.isCancelled() && task.getSelection().radiusX() != PregenPlan.TILE / 2
					&& task.getSelection().radiusX() != OLD_RADIUS)
				.isPresent() && resume(world);
		}

		static boolean resume(String world) {
			ChunkyAPI api = api();
			return api != null && api.continueTask(world);
		}
	}
}
