package com.jaymospowers.water;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Solar;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.serialization.Codec;
import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;

/**
 * The sea really rising and falling (the Solar day plan's T6; Andy: "try it behind a setting", off by default). With
 * {@code /tides on}, the sea's edge near every player at home rises and falls with {@link Solar#homeTide}, by eighths of a
 * block: up to a block above the sea as the world made it at an ordinary spring high water, two blocks at a king tide's,
 * and a block below at a spring low water (Andy's picks, 2026-12-09). It runs within {@link #RADIUS} blocks of a player, on
 * any natural shore (sand, gravel, dirt, grass, mud, clay, stone and the like), and only off the ocean and beaches.
 * <p>
 * How: a survey round each player finds the shore. Over the sea within {@link #BAND} blocks of land, the water above the
 * sea (one block, two at a king tide) and the sea's own top block are "cells", fading out to sea so the water slopes back
 * to the open sea's level; on land, every empty block at the sea's height joined to it over natural ground is a cell too,
 * up to {@link #INLAND} blocks in. Each cell holds plain water of the amount the tide asks (0 to 8 eighths, flowing water,
 * so no bucket takes it), and {@code SeaTidesFluidMixin} keeps that water from spreading or draining while it is held
 * ({@link #held}). A cell only ever takes empty air or plain water: a block put there drops it, and anything else is never
 * touched. When nobody is near, or the tides are turned off, every cell goes back to how the world had it.
 * <p>
 * <b>Under a falling world</b> (Andy's Pangaea picks, 2026-12-31: "the tide climbs higher every day") the sea moves by itself, setting or no setting, for as
 * long as one is coming down on the Overworld: its pull lifts each high water a block and a half the first day and three the last ({@link #rise}), and drops
 * each low water as far, so there are cells down to {@link #DEEP} blocks under the sea's top and up to {@link #TALL} over it, on a wider band. High water
 * still comes when the tide table has it. Before a great wave the whole edge of it draws back ({@link #drawBack}).
 * <p>
 * If the pack is ever taken out with cells held, what's left mends itself the way water does: raised water has no spring
 * and drains away the next time a block beside it changes, and a lowered sea's edge fills from the sea beside it.
 * <p>
 * {@code /tides draw} has the sea draw back under a falling world, {@code /tides lag} reports what it costs (milliseconds a tick, blocks changed a minute, the server's tick time), and
 * {@code /tides bench <x> <z> <seconds>} runs a whole tide round a place at speed, for measuring.
 */
public final class SeaTides {
	/** Blocks round each player the sea moves. */
	static final int RADIUS = 48;
	/** Over the sea: cells this far out from land, full height for the first {@link #FULL}, then fading to nothing at {@link #BAND}. */
	static final int BAND = 12, FULL = 4;
	/** On land: how far the water may run in from the sea's edge, at most. */
	static final int INLAND = 24;
	/** A player's shore is surveyed again once they've gone this far (blocks) from where it last was, or this long after (ticks). */
	static final int RESURVEY_MOVE = 8, RESURVEY_TICKS = 600;
	/** Most surveys a tick (server-wide), and the most blocks changed and cells looked at a tick in one level. */
	static final int SURVEYS_A_TICK = 1, CHANGES_A_TICK = 32, LOOKS_A_TICK = 4096;
	/** A cell is let go when no player is within {@link #RADIUS} + this many blocks. */
	static final int LET_GO_MARGIN = 16;
	/** Eighths of a block the sea moves at most: up and down at ordinary tides, up at a king tide. */
	static final int MOST = 8, KING_MOST = 16;
	/** Under a falling world: how far the sea moves on the first of its days, and how much farther each day after (eighths); how many blocks up and down that takes. */
	static final int FIRST_RISE = 12, RISE_A_DAY = 4, DAYS = 4, TALL = 3, DEEP = 3;
	/** Then the band is this wide, full this far out, and this many blocks may change a tick. */
	static final int PULLED_BAND = 20, PULLED_FULL = 8, PULLED_CHANGES = 192;
	/** Drawn back before a wave it stands this low (eighths), and it moves there and back this much at a time, this often (ticks). */
	static final int DRAWN = -32, STEP = 4, STEP_EVERY = 12;
	/** How often (ticks) the held cells are written down, so they are put back after a crash. */
	static final int KEEP_TICKS = 600;
	/** How many ticks {@code /tides lag} looks back over. */
	static final int LAG_TICKS = 1200;

	/** Whether the sea moves (off by default; {@code /tides on|off}), kept on the Overworld. */
	public static final AttachmentType<Boolean> ON = AttachmentRegistry.create(JaymosPowers.id("sea_tides_on"),
		builder -> builder.persistent(Codec.BOOL));
	/** The cells held when last written down: raised (air as the world made them) and lowered (the sea's top). */
	public static final AttachmentType<List<Long>> RAISED = AttachmentRegistry.create(JaymosPowers.id("sea_tides_raised"),
		builder -> builder.persistent(Codec.LONG.listOf()));
	public static final AttachmentType<List<Long>> LOWERED = AttachmentRegistry.create(JaymosPowers.id("sea_tides_lowered"),
		builder -> builder.persistent(Codec.LONG.listOf()));

	/** A cell: the sea's top block (layer 0) or one under it (-1 and down), water as the world made it, or a block above it (layer 1 and up), air as made. */
	private static final class Cell {
		byte layer;
		/** How much of the tide reaches it (1 near the shore, fading out to sea). */
		float weight;
		/** The amount (eighths) last set here: 8 for the sea as made at layer 0, 0 for air above it. */
		byte amount;
		/** Still within a player's reach at the last check. */
		boolean kept = true;

		Cell(int layer, float weight) {
			this.layer = (byte) layer;
			this.weight = weight;
			this.amount = (byte) made(layer);
		}

		boolean natural() {
			return amount == made(layer);
		}
	}

	/** Home's cells by position, the order they're looked at in, and where the look has got to. */
	private static final Long2ObjectOpenHashMap<Cell> CELLS = new Long2ObjectOpenHashMap<>();
	private static final LongArrayList ORDER = new LongArrayList();
	private static int cursor;
	/** Positions whose water is held (not as the world made it): the fluid mixin keeps these still. */
	private static final LongOpenHashSet HELD = new LongOpenHashSet();
	/** Where each player's shore was last surveyed (packed x/z) and when. */
	private static final java.util.Map<java.util.UUID, long[]> SURVEYED = new java.util.HashMap<>();

	/** {@code /tides bench}: a place surveyed as if a player stood there, and the clock run fast through a tide. */
	private record Bench(int x, int z, long startClock, long started, int ticks, CommandSourceStack source) {
	}

	private static Bench bench;
	/** Nanoseconds and blocks changed per tick, the last {@link #LAG_TICKS}; surveys and their nanoseconds. */
	private static final long[] NANOS = new long[LAG_TICKS];
	private static final int[] CHANGED = new int[LAG_TICKS];
	private static int lagAt, surveys;
	private static long surveyNanos, surveyMost, benchNanosMost;
	private static boolean on;

	private SeaTides() {
	}

	public static void init() {
		ServerLifecycleEvents.SERVER_STARTED.register(SeaTides::started);
		ServerTickEvents.END_SERVER_TICK.register(SeaTides::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(SeaTides::stopping);
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> dispatcher.register(
			Commands.literal("tides")
				.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.executes(c -> status(c.getSource()))
				.then(Commands.literal("on").executes(c -> turn(c.getSource(), true)))
				.then(Commands.literal("off").executes(c -> turn(c.getSource(), false)))
				.then(Commands.literal("draw").executes(c -> {
					if (near < 0.0) {
						c.getSource().sendFailure(Component.literal("The sea only draws back while a world is falling on the Overworld."));
						return 0;
					}
					drawBack(c.getSource().getServer().overworld(), 400);
					c.getSource().sendSuccess(() -> Component.literal("The sea draws back for twenty seconds."), true);
					return 1;
				}))
				.then(Commands.literal("lag").executes(c -> lag(c.getSource())))
				.then(Commands.literal("bench")
					.then(Commands.argument("x", IntegerArgumentType.integer())
						.then(Commands.argument("z", IntegerArgumentType.integer())
							.then(Commands.argument("seconds", IntegerArgumentType.integer(10, 600))
								.executes(c -> startBench(c.getSource(), IntegerArgumentType.getInteger(c, "x"),
									IntegerArgumentType.getInteger(c, "z"), IntegerArgumentType.getInteger(c, "seconds")))))))));
	}

	/** Whether the water at {@code pos} is held by the tide, so it neither spreads nor drains ({@code SeaTidesFluidMixin}). */
	public static boolean held(LevelAccessor level, BlockPos pos) {
		return !HELD.isEmpty() && level instanceof ServerLevel server && server.dimension() == Level.OVERWORLD && HELD.contains(pos.asLong());
	}

	// ---------------------------------------------------------------- the switch, and putting things back

	private static void started(MinecraftServer server) {
		reset();
		ServerLevel home = server.overworld();
		on = home.getAttachedOrElse(ON, false);
		// whatever was held when the server last stopped (or crashed) goes back, unless the tide still wants it
		for (long at : home.getAttachedOrElse(RAISED, List.of())) {
			Cell cell = new Cell(1, 0.0F);
			cell.amount = 1;
			adopt(at, cell);
		}
		for (long at : home.getAttachedOrElse(LOWERED, List.of())) {
			Cell cell = new Cell(0, 0.0F);
			cell.amount = 0;
			adopt(at, cell);
		}
	}

	private static void adopt(long at, Cell cell) {
		cell.kept = false;
		CELLS.put(at, cell);
		ORDER.add(at);
		HELD.add(at);
	}

	private static void reset() {
		CELLS.clear();
		ORDER.clear();
		HELD.clear();
		SURVEYED.clear();
		cursor = 0;
		bench = null;
		unforce = null;
		running = null;
		near = -1.0;
		stands = 0;
		drawnUntil = 0L;
	}

	/** Puts back all that can be now. */
	private static void putBack(ServerLevel home) {
		for (int i = 0; i < ORDER.size(); i++) {
			long at = ORDER.getLong(i);
			Cell cell = CELLS.get(at);
			if (cell != null && !cell.natural() && loaded(home, BlockPos.getX(at) >> 4, BlockPos.getZ(at) >> 4)) {
				set(home, at, cell, made(cell.layer));
			}
		}
	}

	/**
	 * The Overworld's land is about to be another ({@code pangaea.PangaeaSwitch}): every shore goes back at once to how the world made it, and none of them is
	 * remembered, or the old sea would be put down in the new land.
	 */
	public static void rest(MinecraftServer server) {
		ServerLevel home = server.overworld();
		putBack(home);
		CELLS.clear();
		ORDER.clear();
		HELD.clear();
		SURVEYED.clear();
		cursor = 0;
		running = null;
		keep(home);
	}

	private static void stopping(MinecraftServer server) {
		ServerLevel home = server.overworld();
		// what's in an unloaded chunk is written down and put back next time
		putBack(home);
		keep(home);
		// a bench's forced chunks are never left forced
		if (bench != null) {
			unforce = bench;
		}
		if (unforce != null) {
			Bench done = unforce;
			for (int cx = (done.x - RADIUS) >> 4; cx <= (done.x + RADIUS) >> 4; cx++) {
				for (int cz = (done.z - RADIUS) >> 4; cz <= (done.z + RADIUS) >> 4; cz++) {
					home.setChunkForced(cx, cz, false);
				}
			}
		}
		reset();
	}

	/** Writes down the held cells, so a crash leaves nothing behind for long. */
	private static void keep(ServerLevel home) {
		List<Long> raised = new ArrayList<>(), lowered = new ArrayList<>();
		for (long at : HELD) {
			Cell cell = CELLS.get(at);
			if (cell == null) {
				continue;
			}
			if (cell.layer <= 0) {
				lowered.add(at);
			} else {
				raised.add(at);
			}
		}
		home.setAttached(RAISED, raised.isEmpty() ? null : raised);
		home.setAttached(LOWERED, lowered.isEmpty() ? null : lowered);
	}

	private static int turn(CommandSourceStack source, boolean to) {
		on = to;
		source.getServer().overworld().setAttached(ON, to ? Boolean.TRUE : null);
		source.sendSuccess(() -> Component.literal(to
			? "The sea now rises and falls with the tide within " + RADIUS + " blocks of players at home. /tides lag shows what it costs."
			: "The sea stops moving; every shore goes back to how the world made it."), true);
		return 1;
	}

	private static int status(CommandSourceStack source) {
		ServerLevel home = source.getServer().overworld();
		long clock = clock(home);
		source.sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
			"Sea tides %s. The sea stands %+d eighths of a block%s; %d shore blocks watched, %d holding water off the world's level.",
			on ? "on" : near >= 0.0 ? "on while a world falls" : "off", moves() ? stands : eighths(clock), Solar.kingTide(clock) ? " (a king tide)" : "", CELLS.size(), HELD.size())), false);
		return 1;
	}

	// ---------------------------------------------------------------- the tide's height

	private static long clock(ServerLevel home) {
		if (bench != null) {
			// a whole moon day (two tides) over the bench's length
			long run = home.getGameTime() - bench.started;
			return bench.startClock + run * (Solar.HOME_DAY * 8L / 7L) / Math.max(1, bench.ticks);
		}
		return home.getOverworldClockTime();
	}

	/** The sea's height at home clock time {@code clock}, in eighths of a block off the sea as the world made it. */
	static int eighths(long clock) {
		double share = Solar.homeTide(clock) / Solar.SPRING;
		if (share >= 0.0) {
			boolean king = Solar.kingTide(clock);
			return (int) Math.min(king ? KING_MOST : MOST, Math.round(share * MOST * (king ? 2.0 : 1.0)));
		}
		return (int) Math.max(-MOST, Math.round(share * MOST));
	}

	/** How far up and down the shore the sea goes with a falling world this near (0 to 1), in eighths of a block: more each of its days. */
	static int rise(double near) {
		return FIRST_RISE + RISE_A_DAY * Math.max(0, Math.min(DAYS - 1, (int) (near * DAYS)));
	}

	/** The sea's height at {@code clock} under a falling world this near: high and low water when they always are, all of them as great as the pull makes them. */
	static int pulled(long clock, double near) {
		int most = rise(near);
		return (int) Math.max(-most, Math.min(most, Math.round(Solar.homeTide(clock) / Solar.homeRange(clock) * most)));
	}

	/**
	 * How far up the shore high water comes {@code days} from now for the world falling on the Overworld (eighths of a block); 0 with none falling, or none
	 * by then. (Kingdoms' tide tables ask it by name.)
	 */
	public static int climb(MinecraftServer server, int days) {
		Incursion.State state = Incursion.state(server, SpaceFlight.HOME);
		double near = state.near() + days * Incursion.PACE * Solar.HOME_DAY / Incursion.FAR;
		return state.on() && near < 1.0 ? rise(near) : 0;
	}

	/** The sea draws back from the shore, and comes in again {@code ticks} from now, with a wave behind it. Only under a falling world. (Kingdoms calls it by name.) */
	public static void drawBack(ServerLevel home, int ticks) {
		if (near >= 0.0) {
			drawnUntil = home.getGameTime() + ticks;
		}
	}

	/** How near the world falling on the Overworld is (0 to 1), or less than nothing with none. */
	private static double near = -1.0;
	/** Where the sea stands now under one (eighths), and until when it's drawn back (game time). */
	private static int stands;
	private static long drawnUntil;

	private static boolean moves() {
		return on || bench != null || near >= 0.0;
	}

	/** Where the sea should stand this tick. Pulled, it gets there a step at a time when that's far: it draws back and comes in, and isn't suddenly there. */
	private static int sea(ServerLevel home) {
		if (near < 0.0 || bench != null) {
			return stands = eighths(clock(home));
		}
		int to = home.getGameTime() < drawnUntil ? DRAWN : pulled(clock(home), near);
		if (Math.abs(to - stands) <= 2) {
			stands = to;
		} else if (home.getGameTime() % STEP_EVERY == 0) {
			stands += Math.max(-STEP, Math.min(STEP, to - stands));
		}
		return stands;
	}

	/** What the world made a cell of {@code layer} hold (eighths). */
	static int made(int layer) {
		return layer <= 0 ? MOST : 0;
	}

	/** The amount (eighths) a cell of {@code layer} holds with the sea at {@code sea}, {@code weight} of which reaches it. */
	static int amount(int layer, float weight, int sea) {
		return Math.max(0, Math.min(MOST, Math.round(sea * weight) + MOST * (1 - layer)));
	}

	/** The amount (eighths) {@code cell} should hold with the sea at {@code sea}. */
	private static int wanted(Cell cell, int sea) {
		return cell.kept && moves() ? amount(cell.layer, cell.weight, sea) : made(cell.layer);
	}

	// ---------------------------------------------------------------- each tick

	private static void tick(MinecraftServer server) {
		Incursion.State falls = Incursion.state(server, SpaceFlight.HOME);
		boolean was = near >= 0.0;
		near = falls.on() ? falls.near() : -1.0;
		if (was != near >= 0.0) {
			// (its shores are looked at again, wider or as ever)
			SURVEYED.clear();
			drawnUntil = 0L;
		}
		if (CELLS.isEmpty() && !moves() && unforce == null) {
			return;
		}
		long begun = System.nanoTime();
		ServerLevel home = server.overworld();
		int changed = 0;
		if (Solar.tidal(home)) {
			if (moves()) {
				survey(server, home);
			}
			if (server.getTickCount() % 20 == 0) {
				letGo(server);
			}
			changed = apply(home, sea(home));
		}
		unforceWhenBack(home);
		if (server.getTickCount() % KEEP_TICKS == 0) {
			keep(home);
		}
		long spent = System.nanoTime() - begun;
		NANOS[lagAt] = spent;
		CHANGED[lagAt] = changed;
		lagAt = (lagAt + 1) % LAG_TICKS;
		if (bench != null) {
			benchNanosMost = Math.max(benchNanosMost, spent);
			if (home.getGameTime() - bench.started >= bench.ticks) {
				endBench(home);
			}
		}
	}

	/** Survey the shore round one player (or the bench) who has moved on or not been surveyed for a while. */
	private static void survey(MinecraftServer server, ServerLevel home) {
		if (running != null) {
			// a survey is worked a few rows a tick, so none costs one tick much
			long begun = System.nanoTime();
			boolean finished = running.step(home);
			long spent = System.nanoTime() - begun;
			running.nanos += spent;
			surveyMost = Math.max(surveyMost, spent);
			if (finished) {
				surveys++;
				surveyNanos += running.nanos;
				running = null;
			}
			return;
		}
		long now = home.getGameTime();
		int done = 0;
		if (bench != null) {
			long[] last = SURVEYED.get(BENCH_ID);
			// (again now and then: its chunks load after it starts)
			if (last == null || now - last[1] >= BENCH_RESURVEY) {
				SURVEYED.put(BENCH_ID, new long[] {pack(bench.x, bench.z), now});
				timedSurvey(home, bench.x, com.jaymospowers.compat.Stacked.seaLevel(home), bench.z);
				done++;
			}
		}
		for (ServerPlayer player : home.players()) {
			if (done >= SURVEYS_A_TICK) {
				return;
			}
			if (player.isSpectator()) {
				continue;
			}
			int x = player.getBlockX(), z = player.getBlockZ();
			long[] last = SURVEYED.get(player.getUUID());
			if (last != null && now - last[1] < RESURVEY_TICKS
				&& Math.abs(unpackX(last[0]) - x) < RESURVEY_MOVE && Math.abs(unpackZ(last[0]) - z) < RESURVEY_MOVE) {
				continue;
			}
			SURVEYED.put(player.getUUID(), new long[] {pack(x, z), now});
			timedSurvey(home, x, player.getBlockY(), z);
			done++;
		}
	}

	private static final java.util.UUID BENCH_ID = new java.util.UUID(0L, 0L);
	/** Ticks between the bench's surveys. */
	static final int BENCH_RESURVEY = 100;

	private static long pack(int x, int z) {
		return ((long) x << 32) | (z & 0xFFFFFFFFL);
	}

	private static int unpackX(long packed) {
		return (int) (packed >> 32);
	}

	private static int unpackZ(long packed) {
		return (int) packed;
	}

	private static void timedSurvey(ServerLevel home, int x, int y, int z) {
		running = new Survey(x, z, seaRow(home, x, y, z));
	}

	/**
	 * The height of the sea's top block round {@code (x, y, z)}: read from the water itself, not from the world's settings.
	 * A One Dimension world's settings answer for its top band, and its Overworld band's own can't be trusted to match where
	 * the water really lies, so this looks: the top of the water in ocean and beach columns round the spot, the height most
	 * of them share. Once found it is kept for the server (the sea doesn't move); until then the settings' answer
	 * ({@link com.jaymospowers.compat.Stacked#seaLevel}) is used.
	 */
	static int seaRow(ServerLevel home, int x, int y, int z) {
		MinecraftServer server = home.getServer();
		if (rowFor == server) {
			return row;
		}
		int settings = com.jaymospowers.compat.Stacked.seaLevel(home) - 1;
		// water the tide already holds lowered is the sea's top (the highest of it: under a falling world there's more below, and what's read back after a stop doesn't say which)
		int highest = Integer.MIN_VALUE;
		for (Long2ObjectMap.Entry<Cell> held : CELLS.long2ObjectEntrySet()) {
			if (held.getValue().layer == 0) {
				highest = Math.max(highest, BlockPos.getY(held.getLongKey()));
			}
		}
		if (highest != Integer.MIN_VALUE) {
			return keep(server, highest, "the tide's own cells");
		}
		Int2IntOpenHashMap votes = new Int2IntOpenHashMap();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		long r2 = (long) RADIUS * RADIUS;
		int top = Math.min(home.getMaxY(), y + ROW_LOOK_UP), bottom = Math.max(home.getMinY(), y - ROW_LOOK_DOWN);
		for (int dx = -RADIUS; dx <= RADIUS; dx += ROW_STEP) {
			for (int dz = -RADIUS; dz <= RADIUS; dz += ROW_STEP) {
				if ((long) dx * dx + (long) dz * dz > r2 || !loaded(home, (x + dx) >> 4, (z + dz) >> 4)) {
					continue;
				}
				for (int h = top; h >= bottom; h--) {
					BlockState state = home.getBlockState(pos.set(x + dx, h, z + dz));
					if (state.isAir()) {
						continue;
					}
					if (state.is(Blocks.WATER) && state.getFluidState().isSource()) {
						var biome = home.getBiome(pos);
						if (biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_DEEP_OCEAN) || biome.is(BiomeTags.IS_BEACH)) {
							votes.addTo(h, 1);
						}
					}
					break;
				}
			}
		}
		int best = settings, most = 0;
		for (Int2IntMap.Entry vote : votes.int2IntEntrySet()) {
			if (vote.getIntValue() > most) {
				best = vote.getIntKey();
				most = vote.getIntValue();
			}
		}
		if (most >= ROW_VOTES) {
			return keep(server, best, most + " ocean columns");
		}
		rowWhy = "not found yet near " + x + ", " + z + " (the world's settings say " + settings + ")";
		return settings;
	}

	private static int keep(MinecraftServer server, int found, String how) {
		rowFor = server;
		row = found;
		int settings = com.jaymospowers.compat.Stacked.seaLevel(server.overworld()) - 1;
		rowWhy = found + ", from " + how + (found == settings ? "" : " (the world's settings say " + settings + ")");
		JaymosPowers.LOGGER.info("[tides] the sea's top block is at height {}", rowWhy);
		return found;
	}

	/** The server whose sea row was found, the row, and how it was found (for {@code /tides lag}). */
	private static MinecraftServer rowFor;
	private static int row;
	private static String rowWhy = "not looked for yet";
	/** How far above and below the player the sea's top is looked for, every how many blocks, and how many columns must agree. */
	static final int ROW_LOOK_UP = 24, ROW_LOOK_DOWN = 48, ROW_STEP = 6, ROW_VOTES = 6;

	/** The survey being worked, if any. */
	private static Survey running;
	/** Rows (of {@code 2 * RADIUS + 1}) of a survey's columns looked at a tick. */
	static final int ROWS_A_TICK = 12;

	/** Every so often: cells nobody is near any longer go back to the world's level (and are then forgotten). */
	private static void letGo(MinecraftServer server) {
		ServerLevel home = server.overworld();
		List<int[]> near = new ArrayList<>();
		for (ServerPlayer player : home.players()) {
			if (!player.isSpectator()) {
				near.add(new int[] {player.getBlockX(), player.getBlockZ()});
			}
		}
		if (bench != null) {
			near.add(new int[] {bench.x, bench.z});
		}
		if (!moves()) {
			// (the sea is still again: what's back as it was is forgotten, players about or not)
			near.clear();
		}
		long reach = (long) (RADIUS + LET_GO_MARGIN) * (RADIUS + LET_GO_MARGIN);
		for (var entry : CELLS.long2ObjectEntrySet()) {
			long at = entry.getLongKey();
			int x = BlockPos.getX(at), z = BlockPos.getZ(at);
			boolean kept = false;
			for (int[] p : near) {
				long dx = x - p[0], dz = z - p[1];
				if (dx * dx + dz * dz <= reach) {
					kept = true;
					break;
				}
			}
			entry.getValue().kept = kept;
		}
		SURVEYED.keySet().removeIf(id -> id != BENCH_ID && home.getServer().getPlayerList().getPlayer(id) == null);
	}

	/** Sets the cells the tide asks for, a few a tick, round-robin; forgets cells that are back as made and let go. */
	private static int apply(ServerLevel home, int sea) {
		int changed = 0, looked = 0;
		while (!ORDER.isEmpty() && changed < (near >= 0.0 ? PULLED_CHANGES : CHANGES_A_TICK) && looked < LOOKS_A_TICK && looked < ORDER.size()) {
			if (cursor >= ORDER.size()) {
				cursor = 0;
			}
			long at = ORDER.getLong(cursor);
			Cell cell = CELLS.get(at);
			looked++;
			if (cell == null) {
				drop(cursor);
				continue;
			}
			int want = wanted(cell, sea);
			if (want != cell.amount) {
				BlockPos pos = BlockPos.of(at);
				if (!loaded(home, pos.getX() >> 4, pos.getZ() >> 4)) {
					cursor++;
					continue;
				}
				if (!set(home, at, cell, want)) {
					// a block was put there, or the water was taken: it's no longer the sea's
					CELLS.remove(at);
					HELD.remove(at);
					drop(cursor);
					continue;
				}
				changed++;
			}
			if (!cell.kept && cell.natural()) {
				CELLS.remove(at);
				HELD.remove(at);
				drop(cursor);
				continue;
			}
			cursor++;
		}
		return changed;
	}

	/** Removes the entry at {@code i} of the look order (swapping the last into its place). */
	private static void drop(int i) {
		int last = ORDER.size() - 1;
		ORDER.set(i, ORDER.getLong(last));
		ORDER.removeLong(last);
	}

	/** Puts {@code amount} eighths of water in {@code cell}; false if what's there now isn't air or plain water (it isn't ours). */
	private static boolean set(ServerLevel home, long at, Cell cell, int amount) {
		BlockPos pos = BlockPos.of(at);
		BlockState now = home.getBlockState(pos);
		if (!now.isAir() && !now.is(Blocks.WATER)) {
			return false;
		}
		BlockState to = amount <= 0 ? Blocks.AIR.defaultBlockState()
			: cell.layer <= 0 && amount >= MOST ? Blocks.WATER.defaultBlockState()
			: Fluids.WATER.getFlowing(Math.min(MOST, amount), false).createLegacyBlock();
		cell.amount = (byte) amount;
		if (cell.natural()) {
			HELD.remove(at);
		} else {
			HELD.add(at);
		}
		if (now != to) {
			// clients told, neighbours not: no block beside it wakes to pour in or fall, and held water never ticks
			home.setBlock(pos, to, Block.UPDATE_CLIENTS);
		}
		return true;
	}

	// ---------------------------------------------------------------- the survey

	/**
	 * Finds the shore round {@code (cx, cz)}: the cells over the sea near land, and the low ground joined to it. The columns
	 * are looked at {@link #ROWS_A_TICK} rows a tick ({@link #step}); the last step joins them up.
	 */
	private static final class Survey {
		final int cx, cz, s;
		final int size = RADIUS * 2 + 1;
		/** Per column: 1 open sea (the world's sea water at its top, air above, in an ocean or on a beach), 2 land, 0 neither/unloaded. */
		final byte[] kind = new byte[size * size];
		final int[] dist = new int[size * size];
		int row = -RADIUS;
		long nanos;

		Survey(int cx, int cz, int s) {
			this.cx = cx;
			this.cz = cz;
			this.s = s;
		}

		/** Looks at the next rows; true once the survey is done. */
		boolean step(ServerLevel home) {
			BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
			long r2 = (long) RADIUS * RADIUS;
			int last = Math.min(RADIUS, row + ROWS_A_TICK - 1);
			for (int dx = row; dx <= last; dx++) {
				for (int dz = -RADIUS; dz <= RADIUS; dz++) {
					if ((long) dx * dx + (long) dz * dz > r2) {
						continue;
					}
					int x = cx + dx, z = cz + dz;
					if (!loaded(home, x >> 4, z >> 4)) {
						continue;
					}
					int i = (dx + RADIUS) * size + dz + RADIUS;
					BlockState top = home.getBlockState(pos.set(x, s, z));
					Cell lowered = CELLS.get(pos.asLong());
					boolean water = lowered != null && lowered.layer == 0 && HELD.contains(pos.asLong())
						|| top.is(Blocks.WATER) && top.getFluidState().isSource();
					if (water && air(home, pos.set(x, s + 1, z))) {
						var biome = home.getBiome(pos);
						if (biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_DEEP_OCEAN) || biome.is(BiomeTags.IS_BEACH)) {
							kind[i] = 1;
							dist[i] = Integer.MAX_VALUE;
							continue;
						}
					}
					kind[i] = 2;
				}
			}
			row = last + 1;
			if (row <= RADIUS) {
				return false;
			}
			int sea = 0;
			for (byte k : kind) {
				if (k == 1) {
					sea++;
				}
			}
			lastSea = sea;
			finish(home, cx, cz, s, kind, dist);
			return true;
		}
	}

	/** Joins a survey's columns up: how far the sea is from land, the cells over it, and the low ground joined to it. */
	/** Open-sea columns the last finished survey found. */
	private static int lastSea;

	private static void finish(ServerLevel home, int cx, int cz, int s, byte[] kind, int[] dist) {
		int size = RADIUS * 2 + 1;
		boolean pulls = near >= 0.0;
		int band = pulls ? PULLED_BAND : BAND, full = pulls ? PULLED_FULL : FULL, tall = pulls ? TALL : 2;
		LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		// how far each sea column is from land, up to the band
		for (int i = 0; i < kind.length; i++) {
			if (kind[i] != 1) {
				continue;
			}
			int ix = i / size, iz = i % size;
			if (touches(kind, size, ix, iz, (byte) 2)) {
				dist[i] = 1;
				queue.enqueue(i);
			}
		}
		while (!queue.isEmpty()) {
			int i = (int) queue.dequeueLong();
			if (dist[i] >= band) {
				continue;
			}
			int ix = i / size, iz = i % size;
			for (int[] d : SIDES) {
				int jx = ix + d[0], jz = iz + d[1];
				if (jx < 0 || jz < 0 || jx >= size || jz >= size) {
					continue;
				}
				int j = jx * size + jz;
				if (kind[j] == 1 && dist[j] > dist[i] + 1) {
					dist[j] = dist[i] + 1;
					queue.enqueue(j);
				}
			}
		}
		// the cells over the sea, and under a falling world those under its top; and from where each layer runs in over the land
		LongArrayFIFOQueue[] land = new LongArrayFIFOQueue[tall];
		Long2IntOpenHashMap[] reached = new Long2IntOpenHashMap[tall];
		for (int l = 0; l < tall; l++) {
			land[l] = new LongArrayFIFOQueue();
			reached[l] = new Long2IntOpenHashMap();
		}
		for (int i = 0; i < kind.length; i++) {
			if (kind[i] != 1 || dist[i] > band) {
				continue;
			}
			int x = cx + i / size - RADIUS, z = cz + i % size - RADIUS;
			float weight = dist[i] <= full ? 1.0F : Math.max(0.0F, 1.0F - (dist[i] - full) / (float) (band - full + 1));
			if (weight <= 0.0F) {
				continue;
			}
			offer(BlockPos.asLong(x, s, z), 0, weight);
			offer(BlockPos.asLong(x, s + 1, z), 1, weight);
			// (a survey spans ticks: a chunk it read rows ago may be gone now)
			if (loaded(home, x >> 4, z >> 4)) {
				for (int up = 2; up <= tall && air(home, pos.set(x, s + up, z)); up++) {
					offer(BlockPos.asLong(x, s + up, z), up, weight);
				}
				for (int down = 1; pulls && down <= DEEP && sea(home, pos.set(x, s - down, z)); down++) {
					offer(BlockPos.asLong(x, s - down, z), -down, weight);
				}
			}
			for (int l = 0; l < tall; l++) {
				if (dist[i] == 1 || l > 0 && dist[i] <= full) {
					land[l].enqueue(pack(x, z));
					reached[l].put(pack(x, z), 0);
				}
			}
		}
		// the low ground joined to it: a block above the sea's top (and a second, for king tides, and a third), over natural ground
		for (int l = 0; l < tall; l++) {
			spreadInland(home, land[l], reached[l], s + 1 + l, l + 1, cx, cz);
		}
	}

	private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

	private static boolean touches(byte[] kind, int size, int ix, int iz, byte what) {
		for (int[] d : SIDES) {
			int jx = ix + d[0], jz = iz + d[1];
			if (jx >= 0 && jz >= 0 && jx < size && jz < size && kind[jx * size + jz] == what) {
				return true;
			}
		}
		return false;
	}

	/** From the sea cells in {@code queue}, out over land at height {@code y}: empty blocks on natural ground (or on this tide's own water below). */
	private static void spreadInland(ServerLevel home, LongArrayFIFOQueue queue, Long2IntOpenHashMap reached, int y, int layer, int cx, int cz) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		long r2 = (long) RADIUS * RADIUS;
		while (!queue.isEmpty()) {
			long at = queue.dequeueLong();
			int x = unpackX(at), z = unpackZ(at);
			int steps = reached.get(at);
			if (steps >= INLAND) {
				continue;
			}
			for (int[] d : SIDES) {
				int nx = x + d[0], nz = z + d[1];
				long key = pack(nx, nz);
				if (reached.containsKey(key) || (long) (nx - cx) * (nx - cx) + (long) (nz - cz) * (nz - cz) > r2 || !loaded(home, nx >> 4, nz >> 4)) {
					continue;
				}
				if (!air(home, pos.set(nx, y, nz))) {
					continue;
				}
				BlockState below = home.getBlockState(pos.set(nx, y - 1, nz));
				Cell under = layer > 1 ? CELLS.get(BlockPos.asLong(nx, y - 1, nz)) : null;
				boolean ours = under != null && under.layer == layer - 1;
				if (!ours && !ground(below)) {
					continue;
				}
				if (below.getFluidState().isSource()) {
					// the sea itself (or a pool): the sea cells cover it, or it isn't joined to the shore here
					continue;
				}
				reached.put(key, steps + 1);
				offer(BlockPos.asLong(nx, y, nz), layer, 1.0F);
				queue.enqueue(key);
			}
		}
	}

	/**
	 * Whether the chunk at {@code chunkX}, {@code chunkZ} is loaded and whole now. Not {@code hasChunk} or {@code isLoaded}:
	 * those only ask whether the chunk is wanted, so one still being made (all round a player who has just been moved far)
	 * passes them, and the block read after it then waits on the server thread until the chunk is done. A survey around a
	 * player carried off to wake far away did that and froze the Deck server 6.4 s (spark, 2026-12-11).
	 */
	static boolean loaded(ServerLevel home, int chunkX, int chunkZ) {
		return home.getChunkSource().getChunkNow(chunkX, chunkZ) != null;
	}

	/** Empty, or water the tide holds there. */
	private static boolean air(ServerLevel home, BlockPos pos) {
		BlockState state = home.getBlockState(pos);
		return state.isAir() || state.is(Blocks.WATER) && HELD.contains(pos.asLong());
	}

	/** The sea's own water, or where the tide holds it lowered. */
	private static boolean sea(ServerLevel home, BlockPos pos) {
		Cell cell = CELLS.get(pos.asLong());
		if (cell != null && cell.layer < 0) {
			return true;
		}
		BlockState state = home.getBlockState(pos);
		return state.is(Blocks.WATER) && state.getFluidState().isSource();
	}

	/** Natural ground a shore is made of: sand, gravel, dirt and grass, mud, clay, terracotta, stone and the like. */
	static boolean ground(BlockState state) {
		return state.is(BlockTags.SAND) || state.is(BlockTags.DIRT) || state.is(BlockTags.MUD) || state.is(BlockTags.TERRACOTTA)
			|| state.is(BlockTags.SUBSTRATE_OVERWORLD) || state.is(BlockTags.BASE_STONE_OVERWORLD)
			|| state.is(Blocks.GRAVEL) || state.is(Blocks.CLAY) || state.is(Blocks.SANDSTONE) || state.is(Blocks.RED_SANDSTONE)
			|| state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.PACKED_ICE);
	}

	/** A cell found by a survey: new, or an old one kept and its weight brought up to date. */
	private static void offer(long at, int layer, float weight) {
		Cell cell = CELLS.get(at);
		if (cell == null) {
			cell = new Cell(layer, weight);
			CELLS.put(at, cell);
			ORDER.add(at);
		} else {
			if (cell.natural() && made(cell.layer) == made(layer)) {
				cell.layer = (byte) layer;
				cell.amount = (byte) made(layer);
			}
			if (cell.layer == layer) {
				cell.weight = weight;
			}
		}
		cell.kept = true;
	}

	// ---------------------------------------------------------------- measuring

	private static int lag(CommandSourceStack source) {
		MinecraftServer server = source.getServer();
		long total = 0, most = 0;
		int blocks = 0;
		for (int i = 0; i < LAG_TICKS; i++) {
			total += NANOS[i];
			most = Math.max(most, NANOS[i]);
			blocks += CHANGED[i];
		}
		double average = total / (double) LAG_TICKS / 1.0e6, worst = most / 1.0e6;
		double tick = server.getAverageTickTimeNanos() / 1.0e6;
		double survey = surveys == 0 ? 0.0 : surveyNanos / (double) surveys / 1.0e6;
		int changedMinute = blocks;
		String line = String.format(Locale.ROOT,
			"Sea tides (%s), last minute: %.3f ms a tick on average, %.2f ms at worst; %d blocks changed; %d shore blocks watched, %d held. "
				+ "Shore surveys: %d so far, %.2f ms each on average, %.2f ms at worst. Whole server tick: %.2f ms on average (of 50). Sea's top block: %s; open sea in the last survey: %d columns.",
			on ? "on" : "off", average, worst, changedMinute, CELLS.size(), HELD.size(), surveys, survey, surveyMost / 1.0e6, tick, rowWhy, lastSea);
		source.sendSuccess(() -> Component.literal(line), false);
		JaymosPowers.LOGGER.info("[tides lag] {}", line);
		return 1;
	}

	private static int startBench(CommandSourceStack source, int x, int z, int seconds) {
		ServerLevel home = source.getServer().overworld();
		if (bench != null) {
			source.sendFailure(Component.literal("A bench is already running."));
			return 0;
		}
		for (int cx = (x - RADIUS) >> 4; cx <= (x + RADIUS) >> 4; cx++) {
			for (int cz = (z - RADIUS) >> 4; cz <= (z + RADIUS) >> 4; cz++) {
				home.setChunkForced(cx, cz, true);
			}
		}
		java.util.Arrays.fill(NANOS, 0L);
		java.util.Arrays.fill(CHANGED, 0);
		surveys = 0;
		surveyNanos = surveyMost = benchNanosMost = 0L;
		bench = new Bench(x, z, home.getOverworldClockTime(), home.getGameTime(), seconds * 20, source);
		SURVEYED.remove(BENCH_ID);
		source.sendSuccess(() -> Component.literal("Running two tides round " + x + ", " + z + " in " + seconds + " seconds..."), true);
		return 1;
	}

	private static void endBench(ServerLevel home) {
		Bench done = bench;
		lag(done.source);
		done.source.sendSuccess(() -> Component.literal(String.format(Locale.ROOT, "Bench done: worst tick of the tides' own work %.2f ms; %d shore blocks watched.",
			benchNanosMost / 1.0e6, CELLS.size())), false);
		JaymosPowers.LOGGER.info("[tides bench] worst {} ms, cells {}", benchNanosMost / 1.0e6, CELLS.size());
		bench = null;
		SURVEYED.remove(BENCH_ID);
		// its chunks stay loaded until its shore is back as the world made it
		unforce = done;
		unforceBy = home.getGameTime() + UNFORCE_MOST;
	}

	/** A finished bench whose chunks are let go once its water is put back (or after {@link #UNFORCE_MOST} ticks). */
	private static Bench unforce;
	private static long unforceBy;
	static final int UNFORCE_MOST = 1200;

	private static void unforceWhenBack(ServerLevel home) {
		if (unforce == null || bench != null || !HELD.isEmpty() && home.getGameTime() < unforceBy) {
			return;
		}
		Bench done = unforce;
		unforce = null;
		for (int cx = (done.x - RADIUS) >> 4; cx <= (done.x + RADIUS) >> 4; cx++) {
			for (int cz = (done.z - RADIUS) >> 4; cz <= (done.z + RADIUS) >> 4; cz++) {
				home.setChunkForced(cx, cz, false);
			}
		}
	}
}
