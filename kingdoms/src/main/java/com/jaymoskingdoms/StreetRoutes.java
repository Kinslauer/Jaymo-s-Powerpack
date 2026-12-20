package com.jaymoskingdoms;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.LongFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import org.jspecify.annotations.Nullable;

/**
 * How a town's street finds its way ({@link Streets}), one street at a time. First its ground is read on the server
 * thread, {@link #COLUMNS_PER_TICK} columns a tick at most, over the box round its points (and {@link #MARGIN} more): each
 * {@link #CELL}-block cell's height, its water, a wild tree, or whether nothing may go there (a building, a plot, a
 * player's house or what they placed, lava, land not yet loaded, or off the realm's land for a lord's street). Then, off
 * the server thread, King's Roads' own A* ({@link Roads#search}) finds the way between its points over those cells,
 * disliking climbs (a cell rising more than {@link #CLIFF_RISE} counts as a cliff), water and trees, and never crossing
 * what's kept (grown a cell, so its edges keep clear too). The way is smoothed and walked out a block at a time; its
 * heights evened out and then held to a block's climb from one point to the next, so it's cut or filled to grade; where
 * that leaves more than {@link #FILL_MOST} of air or any water under it, it's a bridge, at most {@link #BRIDGE_MOST}
 * long. Lantern posts go beside it every {@link #LAMP_EVERY} points where the ground suits.
 */
final class StreetRoutes {
	/** Blocks a planning cell, how far beyond the points' box the way may stray, and the most cells A* looks at. */
	static final int CELL = 2, MARGIN = 24, MOST_CELLS = 24000;
	/** A cell climbing more than this from the last is a cliff to A*. */
	static final int CLIFF_RISE = 2;
	/** The biggest box of cells a street's ground is read over. */
	static final int MOST_BOX = 180 * 180;
	/** Columns of ground read a tick, at most. */
	static final int COLUMNS_PER_TICK = 512;
	/** Cells an end may move to the nearest open ground; points either side its heights are evened over. */
	static final int SNAP = 3, SMOOTH = 3;
	/** More than this of air under it, it's a bridge; the longest bridge; water this deep is counted. */
	static final int FILL_MOST = 3, BRIDGE_MOST = 8, DEEP_COUNT = 12;
	/** A lantern post every this many points; how far under something made the ground is looked for (a gate's way through). */
	static final int LAMP_EVERY = 12, UNDER = 8;

	/** What a cell is. */
	static final byte OPEN = 0, TREE = 1, WET = 2, BLOCKED = 3, UNKNOWN = 4;

	/** What a route came to: its middle line a block a point at its heights, its bridges (points), its posts' feet; or a problem. */
	record Route(List<Long> centre, List<Integer> bridges, List<Long> lamps, int problem) {
		static Route failed(int problem) {
			return new Route(List.of(), List.of(), List.of(), problem);
		}
	}

	/** One street being routed: its faction, id, half its width, its points, whether it keeps to the land; its ground as read. */
	private static final class Job {
		final int faction, street, half;
		final List<int[]> via;
		final boolean landOnly;
		final int cx0, cz0, nx, nz;
		final int[] surface;
		final byte[] kind, depth;
		final List<int[]> taken;
		final Palette palette;
		int next;
		boolean dropped;
		@Nullable CompletableFuture<Route> routing;

		Job(int faction, int street, int half, List<int[]> via, boolean landOnly, int cx0, int cz0, int nx, int nz, List<int[]> taken, Palette palette) {
			this.faction = faction;
			this.street = street;
			this.half = half;
			this.via = via;
			this.landOnly = landOnly;
			this.cx0 = cx0;
			this.cz0 = cz0;
			this.nx = nx;
			this.nz = nz;
			this.surface = new int[nx * nz];
			this.kind = new byte[nx * nz];
			this.depth = new byte[nx * nz];
			this.taken = taken;
			this.palette = palette;
		}
	}

	private static final ExecutorService ROUTER = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "Kingdoms street planner");
		t.setDaemon(true);
		return t;
	});
	private static final ArrayDeque<Job> QUEUE = new ArrayDeque<>();
	private static @Nullable Job current;

	private StreetRoutes() {
	}

	/** Street {@code s} of {@code f} is set to be routed ({@code landOnly}: its every cell on {@code f}'s land). */
	static void queue(ServerLevel level, Faction f, Streets.Street s, boolean landOnly) {
		if (has(f.id(), s.id())) {
			return;
		}
		List<int[]> via = new ArrayList<>();
		int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
		for (int i = 0; i + 1 < s.via().size(); i += 2) {
			int x = s.via().get(i), z = s.via().get(i + 1);
			via.add(new int[] {x, z});
			minX = Math.min(minX, x);
			maxX = Math.max(maxX, x);
			minZ = Math.min(minZ, z);
			maxZ = Math.max(maxZ, z);
		}
		if (via.size() < 2) {
			Streets.routed(level.getServer(), f.id(), s.id(), Route.failed(Streets.NO_WAY));
			return;
		}
		int cx0 = Math.floorDiv(minX - MARGIN, CELL), cz0 = Math.floorDiv(minZ - MARGIN, CELL);
		int nx = Math.floorDiv(maxX + MARGIN, CELL) - cx0 + 1, nz = Math.floorDiv(maxZ + MARGIN, CELL) - cz0 + 1;
		if ((long)nx * nz > MOST_BOX) {
			Streets.routed(level.getServer(), f.id(), s.id(), Route.failed(Streets.TOO_BIG));
			return;
		}
		QUEUE.add(new Job(f.id(), s.id(), s.width() / 2, via, landOnly, cx0, cz0, nx, nz, Planner.taken(level, f), Palette.at(level, f.seat())));
	}

	/** Street {@code street} of faction {@code faction} is being routed, or waits to be. */
	static boolean has(int faction, int street) {
		if (current != null && !current.dropped && current.faction == faction && current.street == street) {
			return true;
		}
		for (Job j : QUEUE) {
			if (j.faction == faction && j.street == street) {
				return true;
			}
		}
		return false;
	}

	/** A faction has a street being routed, or waiting to be. */
	static boolean busy(int faction) {
		if (current != null && !current.dropped && current.faction == faction) {
			return true;
		}
		for (Job j : QUEUE) {
			if (j.faction == faction) {
				return true;
			}
		}
		return false;
	}

	/** Street {@code street}'s routing is let go (it was taken off the plan). */
	static void forget(int faction, int street) {
		QUEUE.removeIf(j -> j.faction == faction && j.street == street);
		if (current != null && current.faction == faction && current.street == street) {
			current.dropped = true;
		}
	}

	static void clear() {
		QUEUE.clear();
		if (current != null && current.routing != null) {
			current.routing.cancel(true);
		}
		current = null;
	}

	/** A tick's reading of the street being routed; its way handed over once found. */
	static void tick(MinecraftServer server) {
		if (current == null) {
			current = QUEUE.poll();
			if (current == null) {
				return;
			}
		}
		Job j = current;
		if (j.dropped) {
			if (j.routing == null || j.routing.isDone()) {
				current = null;
			}
			return;
		}
		if (j.routing == null) {
			Faction f = Factions.get(server, j.faction);
			if (f == null || f.fallen()) {
				current = null;
				return;
			}
			ServerLevel level = Factions.level(server);
			int per = CELL * CELL, main = (CELL / 2) * CELL + CELL / 2;
			int total = j.nx * j.nz * per;
			int[] out = new int[2];
			for (int done = 0; done < COLUMNS_PER_TICK && j.next < total; done++, j.next++) {
				int cell = j.next / per, sub = j.next % per;
				int x = (j.cx0 + cell % j.nx) * CELL + sub % CELL, z = (j.cz0 + cell / j.nx) * CELL + sub / CELL;
				byte k = classify(level, f, j, x, z, out);
				if (sub == main) {
					// (the cell's own height and water are its middle column's, as A* reads it; anything kept in it keeps it all)
					j.surface[cell] = out[0];
					j.depth[cell] = (byte)Math.min(out[1], 127);
					if (j.kind[cell] < BLOCKED) {
						j.kind[cell] = k;
					}
				} else if (k >= BLOCKED && j.kind[cell] < k) {
					j.kind[cell] = k;
				}
			}
			if (j.next >= total) {
				j.routing = CompletableFuture.supplyAsync(() -> route(j), ROUTER);
			}
			return;
		}
		if (!j.routing.isDone()) {
			return;
		}
		current = null;
		Route r;
		try {
			r = j.routing.join();
		} catch (RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("a street couldn't be routed", e);
			r = Route.failed(Streets.NO_WAY);
		}
		Streets.routed(server, j.faction, j.street, r);
	}

	// ---- reading the ground (server thread) -------------------------------------------------------------------------

	/** Column ({@code x}, {@code z}) for a street: what it is ({@link #OPEN}...); {@code out}: its ground block's height, its water's depth. */
	private static byte classify(ServerLevel level, Faction f, Job j, int x, int z, int[] out) {
		out[0] = 0;
		out[1] = 0;
		if (!Loaded.made(level, x, z)) {
			return UNKNOWN;
		}
		if (j.landOnly && !Streets.onLand(f, x, z)) {
			return BLOCKED;
		}
		for (int[] t : j.taken) {
			if (x >= t[0] && x <= t[2] && z >= t[1] && z <= t[3]) {
				return BLOCKED;
			}
		}
		BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z)).below();
		BlockState state = level.getBlockState(top);
		FluidState fluid = level.getFluidState(top);
		out[0] = top.getY();
		if (!fluid.isEmpty()) {
			if (fluid.is(FluidTags.LAVA)) {
				return BLOCKED;
			}
			int depth = 1;
			while (depth < DEEP_COUNT && level.getFluidState(top.below(depth)).is(FluidTags.WATER)) {
				depth++;
			}
			out[1] = depth;
			return WET;
		}
		if (Streets.isColumn(level.getServer(), x, z)) {
			// (another street: crossed or joined)
			return OPEN;
		}
		if (state.is(BlockTags.LOGS)) {
			// a wild tree is felled for it; a log wall or a log house is not
			BlockState over = level.getBlockState(top.above());
			boolean wild = over.getBlock() instanceof LeavesBlock && !over.getValue(LeavesBlock.PERSISTENT);
			return wild && !Placed.any(level, top) ? TREE : BLOCKED;
		}
		if (ground(state, j.palette)) {
			return Placed.any(level, top) ? BLOCKED : OPEN;
		}
		// something made over the ground: a way under it (a gate, an arch), else a building
		for (int d = 1; d <= UNDER; d++) {
			BlockPos at = top.below(d);
			if (ground(level.getBlockState(at), j.palette) && room(level, at.above()) && room(level, at.above(2))) {
				out[0] = at.getY();
				return Placed.any(level, at) ? BLOCKED : OPEN;
			}
		}
		return BLOCKED;
	}

	/** Ground a street may be laid on: the land's own, a path, the realm's road stone. */
	private static boolean ground(BlockState state, Palette palette) {
		return Storehouse.ground(state) || state.is(Blocks.DIRT_PATH) || state.is(Blocks.GRAVEL) || Planner.road(state, palette);
	}

	/** Room to walk at {@code at}: air, or a plant. */
	private static boolean room(ServerLevel level, BlockPos at) {
		BlockState s = level.getBlockState(at);
		return s.isAir() || s.canBeReplaced() && s.getFluidState().isEmpty();
	}

	// ---- the way (off the server thread) ----------------------------------------------------------------------------

	private static Route route(Job j) {
		int n = j.nx * j.nz;
		boolean unknown = false;
		// what's kept, grown a cell, so a street's edges keep clear of it too
		boolean[] stop = new boolean[n];
		for (int cz = 0; cz < j.nz; cz++) {
			for (int cx = 0; cx < j.nx; cx++) {
				byte k = j.kind[cz * j.nx + cx];
				if (k < BLOCKED) {
					continue;
				}
				unknown |= k == UNKNOWN;
				for (int dz = -1; dz <= 1; dz++) {
					for (int dx = -1; dx <= 1; dx++) {
						int x = cx + dx, z = cz + dz;
						if (x >= 0 && z >= 0 && x < j.nx && z < j.nz) {
							stop[z * j.nx + x] = true;
						}
					}
				}
			}
		}
		Roads.Ground outside = new Roads.Ground(0, 0, true);
		LongFunction<Roads.Ground> ground = key -> {
			int cx = Math.floorDiv(Streets.unpackX(key), CELL) - j.cx0, cz = Math.floorDiv(Streets.unpackZ(key), CELL) - j.cz0;
			if (cx < 0 || cz < 0 || cx >= j.nx || cz >= j.nz) {
				return outside;
			}
			int i = cz * j.nx + cx;
			byte k = j.kind[i];
			// (a tree costs as a shallow ford does: it's felled, but a way round it is better)
			return new Roads.Ground(j.surface[i] + 1, k == WET ? j.depth[i] : k == TREE ? 1 : 0, stop[i]);
		};
		int problem = unknown ? Streets.UNKNOWN_GROUND : Streets.NO_WAY;
		// the cells it passes, leg by leg, from each point (moved off what's kept) to the next
		List<double[]> line = new ArrayList<>();
		int[] last = null;
		for (int v = 0; v + 1 < j.via.size(); v++) {
			int[] a = snap(j, stop, j.via.get(v)), b = snap(j, stop, j.via.get(v + 1));
			if (a == null || b == null) {
				return Route.failed(problem);
			}
			List<int[]> cells = Roads.search(ground, centre(a), centre(b), CELL, MARGIN, MOST_CELLS, CLIFF_RISE, false);
			if (cells.isEmpty()) {
				return Route.failed(problem);
			}
			for (int[] c : cells) {
				if (last != null && last[0] == c[0] && last[1] == c[1]) {
					continue;
				}
				line.add(new double[] {c[0] * CELL + CELL / 2.0, c[1] * CELL + CELL / 2.0});
				last = c;
			}
		}
		if (line.size() < 2) {
			return Route.failed(problem);
		}
		// its corners rounded twice
		for (int pass = 0; pass < 2; pass++) {
			List<double[]> round = new ArrayList<>();
			round.add(line.getFirst());
			for (int i = 0; i + 1 < line.size(); i++) {
				double[] p = line.get(i), q = line.get(i + 1);
				round.add(new double[] {p[0] * 0.75 + q[0] * 0.25, p[1] * 0.75 + q[1] * 0.25});
				round.add(new double[] {p[0] * 0.25 + q[0] * 0.75, p[1] * 0.25 + q[1] * 0.75});
			}
			round.add(line.getLast());
			line = round;
		}
		// walked out a block at a time
		List<double[]> steps = new ArrayList<>();
		steps.add(line.getFirst());
		double carry = 0.0;
		for (int i = 0; i + 1 < line.size(); i++) {
			double[] p = line.get(i), q = line.get(i + 1);
			double len = Math.hypot(q[0] - p[0], q[1] - p[1]);
			double s = 1.0 - carry;
			while (s <= len) {
				double t = s / len;
				steps.add(new double[] {Mth.lerp(t, p[0], q[0]), Mth.lerp(t, p[1], q[1])});
				s += 1.0;
			}
			carry = len - (s - 1.0);
		}
		steps.add(line.getLast());
		// one point a column
		List<int[]> points = new ArrayList<>();
		for (double[] s : steps) {
			int x = Mth.floor(s[0]), z = Mth.floor(s[1]);
			if (points.isEmpty() || points.getLast()[0] != x || points.getLast()[1] != z) {
				points.add(new int[] {x, z});
			}
		}
		int m = points.size();
		int[] raw = new int[m];
		boolean[] wet = new boolean[m];
		for (int i = 0; i < m; i++) {
			int c = cellAt(j, points.get(i)[0], points.get(i)[1]);
			raw[i] = c < 0 ? 0 : j.surface[c];
			wet[i] = c >= 0 && j.kind[c] == WET;
		}
		// its heights: the ground's evened out (water's not counted), never under the water's top
		int[] y = new int[m];
		for (int i = 0; i < m; i++) {
			double sum = 0.0;
			int count = 0;
			for (int k = Math.max(0, i - SMOOTH); k <= Math.min(m - 1, i + SMOOTH); k++) {
				if (!wet[k]) {
					sum += raw[k];
					count++;
				}
			}
			y[i] = count == 0 ? raw[i] : (int)Math.round(sum / count);
			if (wet[i]) {
				y[i] = Math.max(y[i], raw[i]);
			}
		}
		// then held to a block's climb a point, both ways, until it holds (water's top still the least over water)
		for (int pass = 0; pass < 8; pass++) {
			boolean changed = false;
			for (int i = 1; i < m; i++) {
				int was = y[i];
				y[i] = Mth.clamp(y[i], y[i - 1] - 1, y[i - 1] + 1);
				changed |= was != y[i];
			}
			for (int i = m - 2; i >= 0; i--) {
				int was = y[i];
				y[i] = Mth.clamp(y[i], y[i + 1] - 1, y[i + 1] + 1);
				changed |= was != y[i];
			}
			for (int i = 0; i < m; i++) {
				if (wet[i] && y[i] < raw[i]) {
					y[i] = raw[i];
					changed = true;
				}
			}
			if (!changed) {
				break;
			}
		}
		// bridges: water under it, or more air than a fill
		List<Integer> bridges = new ArrayList<>();
		int run = 0;
		for (int i = 0; i < m; i++) {
			if (wet[i] || y[i] - raw[i] > FILL_MOST) {
				bridges.add(i);
				if (++run > BRIDGE_MOST) {
					return Route.failed(Streets.LONG_BRIDGE);
				}
			} else {
				run = 0;
			}
		}
		List<Long> centre = new ArrayList<>(m);
		for (int i = 0; i < m; i++) {
			centre.add(BlockPos.asLong(points.get(i)[0], y[i], points.get(i)[1]));
		}
		// lantern posts beside it, sides by turns, where the ground there is about level with it
		List<Long> lamps = new ArrayList<>();
		java.util.Set<Integer> bridged = new java.util.HashSet<>(bridges);
		for (int i = LAMP_EVERY / 2, side = 1; i < m; i += LAMP_EVERY, side = -side) {
			if (bridged.contains(i)) {
				continue;
			}
			BlockPos at = Streets.beside(centre, i, side * (j.half + 2));
			int c = cellAt(j, at.getX(), at.getZ());
			if (c >= 0 && j.kind[c] == OPEN && Math.abs(j.surface[c] - y[i]) <= 1) {
				lamps.add(new BlockPos(at.getX(), j.surface[c] + 1, at.getZ()).asLong());
			}
		}
		return new Route(centre, bridges, lamps, Streets.NO_PROBLEM);
	}

	/** The cell index of column ({@code x}, {@code z}) in {@code j}'s box, or -1. */
	private static int cellAt(Job j, int x, int z) {
		int cx = Math.floorDiv(x, CELL) - j.cx0, cz = Math.floorDiv(z, CELL) - j.cz0;
		return cx < 0 || cz < 0 || cx >= j.nx || cz >= j.nz ? -1 : cz * j.nx + cx;
	}

	/** The cell of point {@code p} (blocks), or the nearest open one within {@link #SNAP} cells; null if none. */
	private static int @Nullable [] snap(Job j, boolean[] stop, int[] p) {
		int cx = Math.floorDiv(p[0], CELL) - j.cx0, cz = Math.floorDiv(p[1], CELL) - j.cz0;
		for (int r = 0; r <= SNAP; r++) {
			int[] best = null;
			double bestD = Double.MAX_VALUE;
			for (int dx = -r; dx <= r; dx++) {
				for (int dz = -r; dz <= r; dz++) {
					if (Math.max(Math.abs(dx), Math.abs(dz)) != r) {
						continue;
					}
					int x = cx + dx, z = cz + dz;
					if (x < 0 || z < 0 || x >= j.nx || z >= j.nz || stop[z * j.nx + x]) {
						continue;
					}
					double d = dx * dx + dz * dz;
					if (d < bestD) {
						bestD = d;
						best = new int[] {x + j.cx0, z + j.cz0};
					}
				}
			}
			if (best != null) {
				return best;
			}
		}
		return null;
	}

	/** The middle of cell {@code c} (world cell coordinates), as a block position. */
	private static BlockPos centre(int[] c) {
		return new BlockPos(c[0] * CELL + CELL / 2, 0, c[1] * CELL + CELL / 2);
	}
}
