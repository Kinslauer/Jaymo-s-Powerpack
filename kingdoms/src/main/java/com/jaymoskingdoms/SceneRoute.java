package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import org.jspecify.annotations.Nullable;

/**
 * The way someone walks in a cutscene ({@link Staging}), worked out whole before they take the first step: round walls, up
 * and down steps, never through a gap a body doesn't fit. Where they are is then only a matter of how far along the way
 * they've come ({@link #at}), so the same scene walks the same way every time and nobody can get stuck on it.
 * No game classes in here, so it can be tried on its own.
 */
public final class SceneRoute {
	/** What the ground is like, block by block. */
	public interface Ground {
		/** How high someone's feet stand with them in this block (between y and y + 1), or NaN where nobody can stand. */
		double floor(int x, int y, int z);

		/** Whether a body can pass through this block. */
		boolean clear(int x, int y, int z);
	}

	/** The highest step up (blocks) and the deepest step down; half a body's width, and a little over. */
	static final double UP = 1.05, DOWN = 3.0, HALF = 0.31;
	/** The most blocks looked at for one way before it's given up as blocked. */
	static final int MOST = 6000;
	/** How finely a straight line is tried (blocks). */
	private static final double TRY = 0.05;

	/** The way's points, {x, y, z} each, and how far along it each one is. */
	private final double[][] points;
	private final double[] along;

	private SceneRoute(List<double[]> points) {
		this.points = points.toArray(new double[0][]);
		this.along = new double[this.points.length];
		for (int i = 1; i < this.points.length; i++) {
			this.along[i] = this.along[i - 1] + distance(this.points[i - 1], this.points[i]);
		}
	}

	private static double distance(double[] a, double[] b) {
		double x = a[0] - b[0], y = a[1] - b[1], z = a[2] - b[2];
		return Math.sqrt(x * x + y * y + z * z);
	}

	/** A way given point by point (as it came over the wire). */
	public static SceneRoute of(List<double[]> points) {
		return new SceneRoute(points);
	}

	/** The way's points, {x, y, z} each. */
	public double[][] points() {
		return this.points;
	}

	/** How long the way is (blocks, the climbs with it). */
	public double length() {
		return this.along[this.along.length - 1];
	}

	/** Where one is {@code far} along it (blocks), {x, y, z}. */
	public double[] at(double far) {
		if (far <= 0.0 || this.points.length == 1) {
			return this.points[0].clone();
		}
		for (int i = 1; i < this.points.length; i++) {
			if (far <= this.along[i]) {
				double leg = this.along[i] - this.along[i - 1], k = leg < 1.0E-9 ? 1.0 : (far - this.along[i - 1]) / leg;
				double[] a = this.points[i - 1], b = this.points[i];
				return new double[] {a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k, a[2] + (b[2] - a[2]) * k};
			}
		}
		return this.points[this.points.length - 1].clone();
	}

	/** Which way one faces {@code far} along it (the game's yaw, degrees), or {@code or} where the way has no direction. */
	public float yaw(double far, float or) {
		double[] a = at(Math.max(0.0, Math.min(far, length()) - 0.25)), b = at(Math.min(length(), far + 0.45));
		double x = b[0] - a[0], z = b[2] - a[2];
		return x * x + z * z < 1.0E-6 ? or : (float)(Math.toDegrees(Math.atan2(z, x)) - 90.0);
	}

	/** The way from one spot to another, or null if there's none on foot. The ends are where they're asked to be, on the ground there. */
	public static @Nullable SceneRoute find(Ground ground, double fromX, double fromY, double fromZ, double toX, double toY, double toZ) {
		Cell from = cell(ground, fromX, fromY, fromZ), to = cell(ground, toX, toY, toZ);
		if (from == null || to == null) {
			return null;
		}
		List<Cell> cells = search(ground, from, to);
		if (cells == null) {
			return null;
		}
		List<double[]> stops = new ArrayList<>();
		stops.add(new double[] {fromX, from.floor, fromZ});
		for (int i = 1; i < cells.size() - 1; i++) {
			Cell c = cells.get(i);
			stops.add(new double[] {c.x + 0.5, c.floor, c.z + 0.5});
		}
		stops.add(new double[] {toX, to.floor, toZ});
		return new SceneRoute(steps(straightened(ground, stops)));
	}

	/** The corners nobody needs left out: from each stop, on to the furthest one that can be walked to in a straight line. */
	private static List<double[]> straightened(Ground ground, List<double[]> stops) {
		List<double[]> out = new ArrayList<>();
		int i = 0;
		out.add(stops.get(0));
		while (i < stops.size() - 1) {
			int next = i + 1;
			for (int j = Math.min(stops.size() - 1, i + 24); j > i + 1; j--) {
				if (straight(ground, stops.get(i), stops.get(j))) {
					next = j;
					break;
				}
			}
			out.add(stops.get(next));
			i = next;
		}
		return out;
	}

	/** Whether a body can walk straight from {@code a} to {@code b} on level ground all the way. */
	private static boolean straight(Ground ground, double[] a, double[] b) {
		if (Math.abs(a[1] - b[1]) > 1.0E-3) {
			return false;
		}
		double x = b[0] - a[0], z = b[2] - a[2], far = Math.sqrt(x * x + z * z);
		int tries = (int)Math.ceil(far / TRY);
		int y = (int)Math.floor(a[1] + 1.0E-6);
		for (int i = 0; i <= tries; i++) {
			double k = tries == 0 ? 0.0 : (double)i / tries;
			double px = a[0] + x * k, pz = a[2] + z * k;
			for (int c = 0; c < 4; c++) {
				double floor = ground.floor((int)Math.floor(px + ((c & 1) == 0 ? -HALF : HALF)), y, (int)Math.floor(pz + ((c & 2) == 0 ? -HALF : HALF)));
				if (!(Math.abs(floor - a[1]) < 1.0E-3)) {
					return false;
				}
			}
		}
		return true;
	}

	/**
	 * Steps put in: a rise is climbed before the body meets its edge, a drop taken once the body is past it, so nobody walks
	 * through a block's corner (and the server, which moves a player's body itself to check it, comes out at the same spot).
	 */
	private static List<double[]> steps(List<double[]> stops) {
		List<double[]> out = new ArrayList<>();
		out.add(stops.get(0));
		for (int i = 1; i < stops.size(); i++) {
			double[] a = stops.get(i - 1), b = stops.get(i);
			double x = b[0] - a[0], z = b[2] - a[2], flat = Math.sqrt(x * x + z * z), rise = b[1] - a[1];
			if (Math.abs(rise) > 1.0E-3 && flat > 1.0E-3) {
				// how far along the block's edge is, going by the first block line crossed
				double edge = edge(a, b, flat);
				double from = rise > 0.0 ? Math.max(0.0, edge - HALF - 0.12) : Math.min(flat, edge + HALF);
				double to = rise > 0.0 ? Math.max(0.0, edge - HALF - 0.02) : Math.min(flat, edge + HALF + 0.12);
				out.add(new double[] {a[0] + x * from / flat, a[1], a[2] + z * from / flat});
				out.add(new double[] {a[0] + x * to / flat, b[1], a[2] + z * to / flat});
			}
			out.add(b);
		}
		return out;
	}

	private static double edge(double[] a, double[] b, double flat) {
		double best = flat * 0.5;
		boolean found = false;
		for (int axis = 0; axis < 3; axis += 2) {
			double d = b[axis] - a[axis];
			if (Math.floor(a[axis]) != Math.floor(b[axis])) {
				double line = d > 0.0 ? Math.floor(b[axis]) : Math.floor(a[axis]);
				double at = flat * (line - a[axis]) / d;
				best = found ? Math.min(best, at) : at;
				found = true;
			}
		}
		return best;
	}

	// ---- the search ----------------------------------------------------------------------------------------------------

	private static final class Cell {
		final int x, y, z;
		final double floor;
		double spent, guess;
		boolean done;
		@Nullable Cell before;

		Cell(int x, int y, int z, double floor) {
			this.x = x;
			this.y = y;
			this.z = z;
			this.floor = floor;
		}
	}

	private record Key(int x, int y, int z) {
	}

	/** The block someone at this spot stands in (their feet a little into the ground or over it still counts). */
	private static @Nullable Cell cell(Ground ground, double x, double y, double z) {
		int bx = (int)Math.floor(x), by = (int)Math.floor(y + 1.0E-6), bz = (int)Math.floor(z);
		for (int dy : new int[] {0, -1, 1, -2}) {
			double floor = ground.floor(bx, by + dy, bz);
			if (!Double.isNaN(floor)) {
				return new Cell(bx, by + dy, bz, floor);
			}
		}
		return null;
	}

	private static @Nullable List<Cell> search(Ground ground, Cell from, Cell to) {
		Map<Key, Cell> seen = new HashMap<>();
		// (ties broken by where the block is, so the same ground gives the same way every time)
		PriorityQueue<Cell> open = new PriorityQueue<>((a, b) -> {
			int c = Double.compare(a.guess, b.guess);
			c = c != 0 ? c : Integer.compare(a.x, b.x);
			c = c != 0 ? c : Integer.compare(a.z, b.z);
			return c != 0 ? c : Integer.compare(a.y, b.y);
		});
		from.guess = left(from, to);
		seen.put(new Key(from.x, from.y, from.z), from);
		open.add(from);
		int looked = 0;
		while (!open.isEmpty() && looked++ < MOST) {
			Cell c = open.poll();
			if (c.done) {
				continue;
			}
			c.done = true;
			if (c.x == to.x && c.y == to.y && c.z == to.z) {
				List<Cell> way = new ArrayList<>();
				for (Cell w = c; w != null; w = w.before) {
					way.add(w);
				}
				Collections.reverse(way);
				return way;
			}
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					if (dx == 0 && dz == 0) {
						continue;
					}
					Cell n = next(ground, c, dx, dz);
					if (n == null) {
						continue;
					}
					double spent = c.spent + (dx != 0 && dz != 0 ? 1.41421 : 1.0) + Math.abs(n.floor - c.floor) * 0.8;
					Key key = new Key(n.x, n.y, n.z);
					Cell known = seen.get(key);
					if (known != null && (known.done || known.spent <= spent)) {
						continue;
					}
					n.spent = spent;
					n.guess = spent + left(n, to);
					n.before = c;
					seen.put(key, n);
					open.add(n);
				}
			}
		}
		return null;
	}

	private static double left(Cell a, Cell b) {
		double x = Math.abs(a.x - b.x), z = Math.abs(a.z - b.z);
		return Math.max(x, z) + 0.41421 * Math.min(x, z);
	}

	/** The block one step over from {@code c}, up or down a step, or null where there's no going that way. */
	private static @Nullable Cell next(Ground ground, Cell c, int dx, int dz) {
		if (dx != 0 && dz != 0) {
			// cornerwise only over level ground, with nothing on either side to clip
			double a = ground.floor(c.x + dx, c.y, c.z), b = ground.floor(c.x, c.y, c.z + dz), d = ground.floor(c.x + dx, c.y, c.z + dz);
			return Math.abs(a - c.floor) < 1.0E-3 && Math.abs(b - c.floor) < 1.0E-3 && Math.abs(d - c.floor) < 1.0E-3 ? new Cell(c.x + dx, c.y, c.z + dz, d) : null;
		}
		int x = c.x + dx, z = c.z + dz;
		for (int dy : new int[] {0, 1, -1, -2, -3}) {
			double floor = ground.floor(x, c.y + dy, z);
			if (Double.isNaN(floor)) {
				continue;
			}
			double rise = floor - c.floor;
			if (rise > UP || rise < -DOWN) {
				continue;
			}
			if (rise > 0.2 && !ground.clear(c.x, c.y + 2, c.z)) {
				// no headroom to step up from here
				continue;
			}
			boolean open = true;
			for (int y = c.y + dy + 1; y <= c.y + 1 && open; y++) {
				// (a drop: the body goes over the edge at its own height first)
				open = ground.clear(x, y, z);
			}
			if (open) {
				return new Cell(x, c.y + dy, z, floor);
			}
		}
		return null;
	}
}
