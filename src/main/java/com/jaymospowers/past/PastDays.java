package com.jaymospowers.past;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.pangaea.PangaeaLived;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntMaps;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.Nullable;

/**
 * Every day of the Overworld, kept so it can be walked into later (Andy, 2026-12-29, on days in a mod he saw: "allowing you to
 * go to specific chunks"). A day is put together again from three things:
 * <ul>
 * <li><b>When each chunk was found</b>: the first day it was in some player's view. Land made ahead that nobody has seen isn't
 * found. In a world older than this, whatever anybody had been near counts as found on the first day kept.</li>
 * <li><b>What stood there</b>: the first time anything in sixteen blocks cubed changes on a new day, they're copied as they stood
 * till then ({@link PastSection}). What has never changed since is still there to be read.</li>
 * <li><b>Where players went</b>, twice a second, and townspeople near them ({@link PastFigures}).</li>
 * </ul>
 * When the Overworld's lands join and most of it is another land, the days before still have the old one ({@link PastAges}).
 * When it all takes more than {@link #MOST}, the older days are thinned to one in {@link #THINNED} ({@link #thins}).
 * Only copying is done on the server's own thread; packing and writing are {@link PastStore}'s. Growing, melting and flowing
 * don't count as changes ({@link #weather}), or every wood and river would be copied every day.
 */
public final class PastDays {
	// ---- tuning ----
	/** All of it together takes no more room than this, and nothing is written with less than this left on the disk (bytes). */
	private static final long MOST = 5L << 30, LEAST_LEFT = 15L << 30;
	/** How often it's looked at whether there's room, players' views are gone through, and their steps are written down (ticks). */
	private static final int ROOM_EVERY = 1200, LOOKS_EVERY = 20, STEP_EVERY = 10;
	/** When it's all full, days up to half way from the last time that was so to now are thinned to one in this many, but never the last few. */
	public static final int THINNED = 5;
	private static final int WHOLE = 10;
	/** Steps held before they're written. */
	private static final int STEPS = 120;
	/** A step shorter than this isn't one (blocks). */
	private static final double MOVED = 0.05;
	private static final long DAY = 24000L;
	/** What a step was ({@link PastStore.Step#how}). */
	static final int SNEAKS = 1, SPRINTS = 2, SWIMS = 4, GLIDES = 8, RIDES = 16, GROUND = 32, SLEEPS = 64;

	private static volatile @Nullable PastStore store;
	private static Path folder = Path.of(".");
	/** The day it is, and the first there is (both counted as the game counts days); a clock turned back doesn't bring a day back. */
	private static int today, first;
	/** The day each chunk was found, for each land there has been there ({@link PastAges}). Asked on the chunk threads too ({@link PastLand}). */
	private static final Map<Integer, Long2IntMap> FOUND = new ConcurrentHashMap<>();
	private static final Map<Integer, Long2IntOpenHashMap> FRESH = new HashMap<>();
	private static final Map<UUID, List<PastStore.Step>> STEPPED = new HashMap<>();
	/** Days before this one are thinned: only one in {@link #THINNED} is still there. */
	private static int thin;
	/** They're being thinned now. */
	private static boolean thinning;
	/** No room for more. */
	static boolean full;
	/** What today has cost so far: copies, the server's time (ns), and bytes written. */
	private static int copies;
	private static long nanos, worst;
	private static final AtomicLong BYTES = new AtomicLong();

	private PastDays() {
	}

	public static void init() {
		PastVisits.init();
		PastChanges.init();
		PastFigures.init();
		ServerLifecycleEvents.SERVER_STARTED.register(PastDays::open);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> shut());
		ServerTickEvents.END_SERVER_TICK.register(PastDays::tick);
		// (before a chest is opened: what's taken out first would be gone from the copy)
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level instanceof ServerLevel server) {
				BlockEntity holder = server.getBlockEntity(hit.getBlockPos());
				if (holder != null) {
					changing(holder);
				}
			}
			return InteractionResult.PASS;
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> dispatcher.register(Commands.literal("past")
			.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> {
				c.getSource().sendSuccess(() -> Component.literal(store == null ? "Past days aren't being kept." : "Day " + today + ", kept since day " + first + ". "
					+ FOUND.values().stream().mapToInt(Map::size).sum() + " chunks found. " + cost() + ", " + megabytes(store.size()) + " in all" + (thin > first ? ", days before " + thin + " thinned to one in " + THINNED : "") + (full ? "; no room for more." : ".")), false);
				return 1;
			}).then(Commands.literal("go").then(Commands.argument("day", IntegerArgumentType.integer(0)).executes(c -> {
				int day = IntegerArgumentType.getInteger(c, "day");
				if (!PastVisits.go(c.getSource().getPlayerOrException(), day)) {
					c.getSource().sendFailure(Component.literal("Not to day " + day + ": there's day " + first + " to day " + (today - 1) + ", no more than two at once, and none from inside another."));
					return 0;
				}
				return 1;
			}))).then(Commands.literal("home").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				if (PastVisits.in(player)) {
					PastVisits.back(player, false);
				}
				return 1;
			})).then(Cases.command())));
	}

	// ---------------------------------------------------------------- opening and shutting

	private static void open(MinecraftServer server) {
		folder = server.getWorldPath(LevelResource.ROOT).resolve(JaymosPowers.MOD_ID).resolve("past");
		Path about = folder.resolve("days.txt");
		int now = clock(server);
		today = first = now;
		full = thinning = false;
		thin = Integer.MIN_VALUE;
		boolean looked = false;
		try {
			PastStore opened = PastStore.open(folder);
			if (Files.isRegularFile(about)) {
				for (String line : Files.readAllLines(about)) {
					String[] words = line.trim().split("\\s+");
					if (words.length == 2 && words[1].matches("-?\\d{1,9}")) {
						switch (words[0]) {
							case "first" -> first = Integer.parseInt(words[1]);
							case "last" -> today = Math.max(now, Integer.parseInt(words[1]));
							case "thin" -> thin = Integer.parseInt(words[1]);
							case "looked" -> looked = true;
							default -> {
							}
						}
					}
				}
			}
			PastAges.open(folder, today);
			FOUND.clear();
			for (PastAges.Age age : PastAges.all()) {
				FOUND.put(age.round(), Long2IntMaps.synchronize(opened.found(age.round())));
			}
			FOUND.computeIfAbsent(0, land -> Long2IntMaps.synchronize(new Long2IntOpenHashMap()));
			store = opened;
			PastChanges.open();
			note(looked);
		} catch (IOException e) {
			JaymosPowers.LOGGER.error("Past days can't be kept: {} can't be read or written", folder, e);
			return;
		}
		if (!looked) {
			PastStore opened = store;
			// (land lived in before days were kept)
			PangaeaLived.visited(server, 1L).whenCompleteAsync((chunks, failed) -> {
				if (failed != null) {
					JaymosPowers.LOGGER.warn("Couldn't look for the land that was found before days were kept", failed);
				} else if (store == opened) {
					chunks.forEach(chunk -> find(chunk, first));
					note(true);
				}
			}, server);
		}
	}

	private static void shut() {
		if (store != null) {
			PastChanges.shut();
			PastFigures.forget();
			flush();
			store.close();
			store = null;
		}
		FOUND.clear();
		FRESH.clear();
		STEPPED.clear();
	}

	/** Which days there are, for the next start; {@code looked}: whether older land has been looked through. */
	private static void note(boolean looked) {
		try {
			List<String> lines = new ArrayList<>(List.of("first " + first, "last " + today));
			if (thin > first) {
				lines.add("thin " + thin);
			}
			if (looked || Files.isRegularFile(folder.resolve("days.txt")) && Files.readString(folder.resolve("days.txt")).contains("looked")) {
				lines.add("looked 1");
			}
			Files.write(folder.resolve("days.txt"), lines);
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("Couldn't note which day it is", e);
		}
	}

	private static int clock(MinecraftServer server) {
		return (int) (server.overworld().getOverworldClockTime() / DAY);
	}

	/** What's been found and walked goes to the disk. */
	private static void flush() {
		finds();
		STEPPED.forEach((player, steps) -> store.walked(today, player, steps));
		STEPPED.clear();
	}

	private static void finds() {
		FRESH.forEach((land, chunks) -> store.find(land, chunks));
		FRESH.clear();
	}

	/** The day {@code chunk}, as the land it was on {@code day}, was found; never: far off. */
	private static int foundOn(long chunk, int day) {
		Long2IntMap found = FOUND.get(PastAges.land(chunk, day));
		return found == null ? Integer.MAX_VALUE : found.getOrDefault(chunk, Integer.MAX_VALUE);
	}

	/** The Overworld's lands have joined, or been put back: from today on it's another land. */
	public static void joined() {
		if (store == null) {
			return;
		}
		try {
			finds();
			PastAges.turned(folder, today);
			FOUND.computeIfAbsent(PastAges.all().getLast().round(), land -> Long2IntMaps.synchronize(new Long2IntOpenHashMap()));
		} catch (IOException e) {
			JaymosPowers.LOGGER.error("The days before the lands changed can't be told from those after", e);
		}
	}

	// ---------------------------------------------------------------- the day

	private static void tick(MinecraftServer server) {
		if (store == null) {
			return;
		}
		PastChanges.tick(server);
		int now = server.getTickCount();
		if (now % STEP_EVERY == 0) {
			server.getPlayerList().getPlayers().forEach(PastDays::step);
		}
		if (!full) {
			PastFigures.note(server, store, today);
		}
		if (now % LOOKS_EVERY == 0) {
			int day = clock(server);
			if (day > today) {
				flush();
				JaymosPowers.LOGGER.info("Day {} is kept: {}, {} in all", today, cost(), megabytes(store.size()));
				turn(day);
				note(false);
			}
			server.getPlayerList().getPlayers().forEach(PastDays::look);
			finds();
		}
		if (now % ROOM_EVERY == 0) {
			boolean was = full;
			if (!thinning && store.size() >= MOST) {
				thins(server);
			}
			full = !room();
			if (full && !was) {
				JaymosPowers.LOGGER.warn("No room for more past days: {} kept, and the disk needs {} GB left over", megabytes(store.size()), LEAST_LEFT >> 30);
			}
		}
	}

	static void turn(int day) {
		today = day;
		PastFigures.turn();
		copies = 0;
		nanos = worst = 0L;
		BYTES.set(0L);
	}

	/** Where days are thinned up to next: half way from {@code from}, or the {@code first}, to {@code today}, on a day that stays; no later than {@link #WHOLE} days ago. */
	static int thinTo(int from, int first, int today) {
		int start = Math.max(from, first), to = start + Math.max(THINNED, (today - start) / 2);
		return Math.floorDiv(Math.min(to, today - WHOLE), THINNED) * THINNED;
	}

	/** Older days are thinned to make room, a file at a time. */
	private static void thins(MinecraftServer server) {
		int to = thinTo(thin, first, today), start = first;
		if (to <= Math.max(thin, first)) {
			return;
		}
		thin = to;
		thinning = true;
		note(false);
		long before = store.size();
		PastStore of = store;
		of.thin(day -> has(day, start, to), to).whenCompleteAsync((done, failed) -> {
			if (store != of) {
				return;
			}
			thinning = false;
			if (failed != null) {
				JaymosPowers.LOGGER.warn("Couldn't thin the past days up to day {}", to, failed);
			} else {
				JaymosPowers.LOGGER.info("Past days up to day {} are thinned to one in {}: {} is {} now", to, THINNED, megabytes(before), megabytes(of.size()));
			}
		}, server);
	}

	private static boolean has(int day, int first, int thin) {
		return day >= thin || Math.floorMod(day, THINNED) == 0 || day == first;
	}

	/** {@code day}, or the last one before it that's still there, if older days have been thinned up to {@code thin}. */
	public static int near(int day, int first, int thin) {
		return has(day, first, thin) ? day : Math.max(first, Math.floorDiv(day, THINNED) * THINNED);
	}

	/** {@code day}, or the last one before it that's still there. */
	public static int near(int day) {
		return near(day, first, thin);
	}

	/** The first day none before which are all there. */
	public static int thin() {
		return thin;
	}

	private static boolean room() {
		try {
			return store.size() < MOST && Files.getFileStore(folder).getUsableSpace() > LEAST_LEFT;
		} catch (IOException e) {
			return false;
		}
	}

	private static String cost() {
		return String.format(Locale.ROOT, "%d copies today, %.1f ms of the server's time (%.2f at most), %s", copies, nanos / 1.0e6, worst / 1.0e6, megabytes(BYTES.get()));
	}

	private static String megabytes(long bytes) {
		return String.format(Locale.ROOT, "%.2f MB", bytes / 1048576.0);
	}

	/** The land in {@code player}'s view is found. */
	private static void look(ServerPlayer player) {
		if (player.isSpectator() || player.level().dimension() != Level.OVERWORLD) {
			return;
		}
		int reach = Math.min(player.requestedViewDistance(), player.level().getServer().getPlayerList().getViewDistance());
		ChunkPos at = player.chunkPosition();
		for (int dx = -reach; dx <= reach; dx++) {
			for (int dz = -reach; dz <= reach; dz++) {
				long chunk = ChunkPos.pack(at.x() + dx, at.z() + dz);
				if (dx * dx + dz * dz <= reach * reach && foundOn(chunk, today) == Integer.MAX_VALUE && player.level().getChunkSource().getChunkNow(at.x() + dx, at.z() + dz) != null) {
					find(chunk, today);
				}
			}
		}
	}

	static void find(long chunk, int day) {
		int land = PastAges.land(chunk, today);
		if (FOUND.computeIfAbsent(land, any -> Long2IntMaps.synchronize(new Long2IntOpenHashMap())).putIfAbsent(chunk, day) == 0) {
			FRESH.computeIfAbsent(land, any -> new Long2IntOpenHashMap()).put(chunk, day);
		}
	}

	private static void step(ServerPlayer player) {
		if (full || player.isSpectator() || player.level().dimension() != Level.OVERWORLD) {
			return;
		}
		List<PastStore.Step> steps = STEPPED.computeIfAbsent(player.getUUID(), id -> new ArrayList<>());
		PastStore.Step last = steps.isEmpty() ? null : steps.getLast();
		if (last != null && player.distanceToSqr(last.x(), last.y(), last.z()) < MOVED * MOVED) {
			return;
		}
		int how = (player.isShiftKeyDown() ? SNEAKS : 0) | (player.isSprinting() ? SPRINTS : 0) | (player.isSwimming() ? SWIMS : 0)
			| (player.isFallFlying() ? GLIDES : 0) | (player.isPassenger() ? RIDES : 0) | (player.onGround() ? GROUND : 0) | (player.isSleeping() ? SLEEPS : 0);
		steps.add(new PastStore.Step((int) player.level().getOverworldClockTime(), (float) player.getX(), (float) player.getY(), (float) player.getZ(),
			(byte) Mth.floor(player.getYRot() * 256.0F / 360.0F), (byte) Mth.floor(player.getXRot() * 256.0F / 360.0F), (byte) how));
		if (steps.size() >= STEPS) {
			store.walked(today, player.getUUID(), steps);
			STEPPED.remove(player.getUUID());
		}
	}

	// ---------------------------------------------------------------- what changes

	/** The block at {@code pos} in {@code chunk} is about to be {@code to} (called for every one that's set, so most leave at once). */
	public static void changing(LevelChunk chunk, BlockPos pos, BlockState to) {
		if (store == null || !(chunk.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD || !level.getServer().isSameThread()) {
			return;
		}
		int index = chunk.getSectionIndex(pos.getY());
		if (index < 0 || index >= chunk.getSectionsCount() || kept(chunk, index)) {
			return;
		}
		if (!weather(chunk.getBlockState(pos), to)) {
			copy(level, chunk, index);
		}
	}

	/** The section round height {@code y} of the Overworld's {@code chunk} gets its copy now, if it's still to have one today. */
	static void keep(ServerLevel level, LevelChunk chunk, int y) {
		int index = chunk.getSectionIndex(y);
		if (store != null && !kept(chunk, index)) {
			copy(level, chunk, index);
		}
	}

	/** {@link PastStore#change}, up to yesterday, or the last day that had the same land. */
	static CompletableFuture<List<PastStore.Change>> change(long chunk, int section, int day, List<PastStore.Change> changes) {
		if (store == null) {
			return CompletableFuture.completedFuture(List.of());
		}
		int last = PastAges.last(chunk, day, today);
		return store.change(chunk, section, day, last, changes).thenApply(left -> last == today - 1 ? left : List.of());
	}

	/** Everybody who was about on {@code day}. */
	static CompletableFuture<PastStore.Cast> cast(int day) {
		PastStore from = store;
		return from == null ? CompletableFuture.completedFuture(new PastStore.Cast(Map.of(), Map.of(), Map.of())) : from.cast(day);
	}

	static Path folder() {
		return folder;
	}

	/** What {@code holder} holds is about to change, or may be. */
	public static void changing(BlockEntity holder) {
		if (store == null || !(holder.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD || !level.getServer().isSameThread()) {
			return;
		}
		BlockPos pos = holder.getBlockPos();
		LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
		int index = level.getSectionIndex(pos.getY());
		if (chunk != null && index >= 0 && index < chunk.getSectionsCount() && !kept(chunk, index)) {
			copy(level, chunk, index);
		}
	}

	/** Whether that section needs no copy today: it has one, or nobody had found this chunk before today, or it was another land. */
	private static boolean kept(LevelChunk chunk, int index) {
		PastMark mark = (PastMark) chunk;
		if (mark.jaymospowers$pastDay() != today) {
			long pos = chunk.getPos().pack();
			mark.jaymospowers$pastTurn(today, foundOn(pos, today) >= today || PastAges.fresh(pos, today));
		}
		return mark.jaymospowers$pastKept(index);
	}

	private static void copy(ServerLevel level, LevelChunk chunk, int index) {
		((PastMark) chunk).jaymospowers$pastKeep(index);
		if (full) {
			return;
		}
		long began = System.nanoTime();
		var states = chunk.getSection(index).getStates().copy();
		int section = chunk.getSectionYFromSectionIndex(index);
		List<CompoundTag> holders = new ArrayList<>(0);
		for (Map.Entry<BlockPos, BlockEntity> one : chunk.getBlockEntities().entrySet()) {
			if (SectionPos.blockToSectionCoord(one.getKey().getY()) == section && !one.getValue().isRemoved()) {
				holders.add(one.getValue().saveWithFullMetadata(level.registryAccess()));
			}
		}
		PastStore to = store;
		long pos = chunk.getPos().pack();
		int through = today - 1;
		// (the copy is the store's own from here on, to take apart on its own thread)
		to.keep(pos, section, through, () -> {
			BlockState[] blocks = new BlockState[PastSection.SIZE];
			for (int i = 0; i < blocks.length; i++) {
				blocks[i] = states.get(i & 15, i >> 8, i >> 4 & 15);
			}
			return new PastSection(blocks, holders);
		}).thenAccept(BYTES::addAndGet);
		long took = System.nanoTime() - began;
		copies++;
		nanos += took;
		worst = Math.max(worst, took);
	}

	/** Whether {@code was} turning into {@code now} is only growing, melting, flowing, or a block's own workings. */
	static boolean weather(BlockState was, BlockState now) {
		if (was.is(now.getBlock())) {
			return true;
		}
		int kind = kind(was);
		return kind != 0 && kind == kind(now);
	}

	/** 1: comes and goes by itself (air, water, snow, grass, fire, ice). 2: soil. 0: anything else. */
	private static int kind(BlockState state) {
		if (state.is(BlockTags.REPLACEABLE) || state.is(BlockTags.ICE) || state.is(Blocks.SNOW)) {
			return 1;
		}
		return state.is(BlockTags.DIRT) || state.is(BlockTags.GRASS_BLOCKS) || state.is(Blocks.FARMLAND) || state.is(Blocks.DIRT_PATH) ? 2 : 0;
	}

	// ---------------------------------------------------------------- looking back

	public static int today() {
		return today;
	}

	/** The first day there is. */
	public static int first() {
		return first;
	}

	/** Whether {@code chunk} had been found by the end of {@code day}. */
	public static boolean found(long chunk, int day) {
		return foundOn(chunk, day) <= day;
	}

	/** No chunk at all. */
	static final long NOWHERE = Long.MIN_VALUE;

	/** The chunk nearest {@code chunk} that had been found by the end of {@code day}, or {@link #NOWHERE}. */
	static long nearest(long chunk, int day) {
		if (found(chunk, day)) {
			return chunk;
		}
		long best = NOWHERE;
		double least = Double.MAX_VALUE;
		for (Map.Entry<Integer, Long2IntMap> land : FOUND.entrySet()) {
			synchronized (land.getValue()) {
				for (Long2IntMap.Entry one : land.getValue().long2IntEntrySet()) {
					double far = Math.hypot(ChunkPos.getX(one.getLongKey()) - ChunkPos.getX(chunk), ChunkPos.getZ(one.getLongKey()) - ChunkPos.getZ(chunk));
					if (one.getIntValue() <= day && far < least && PastAges.land(one.getLongKey(), day) == land.getKey()) {
						least = far;
						best = one.getLongKey();
					}
				}
			}
		}
		return best;
	}

	/** How {@code section} (counted from height 0) of {@code chunk} stood at the end of {@code day}; null: as it stands now. */
	public static CompletableFuture<@Nullable PastSection> stood(long chunk, int section, int day) {
		PastStore from = store;
		return from == null ? CompletableFuture.completedFuture(null) : from.stood(chunk, section, day);
	}
}
