package com.jaymospowers.power.zfighter.perrito;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Which of the city map's chunks come to the Maw, and where they go: plain sums, with nothing of the game's in them. The map is a
 * city on an island in a flat sea. The open sea stays behind, so the Maw's own ground and ruins run up to the city's shore; the
 * harbours and a strip of the sea bed come along, dry.
 */
final class PerritoPlan {
	/** The city's west edge in the Maw (chunks east of the broken world), clear of everything that is built round the middle. */
	static final int WEST = 40;
	/** How far (chunks) past the land the sea bed is kept. */
	static final int SHORE = 2;
	/** A chunk is land with this many dry columns (of 256). */
	static final int DRY = 8;
	/** Land this near to land is the same land (chunks); land under this share of the biggest is left behind (a stray rock). */
	private static final int JOINED = 4;
	private static final double STRAY = 0.05;
	/** The square of the city that is cut out for Pangaea (chunks across), and how much a built-up column counts there against a bare one. */
	static final int WINDOW = 72;
	private static final int TALL = 3;

	/** One finished chunk of the map: how many of its columns are dry, how high its low ground is, how many columns stand well over that. */
	record Seen(int dry, int low, int tall) {
	}

	/** The chunks that come (the map's own places), how far they move (chunks), and the corner of the {@link #WINDOW} (its place in the Maw). */
	record Plan(Set<Long> kept, int dx, int dz, int minX, int minZ, int maxX, int maxZ, int windowX, int windowZ, Map<Long, Integer> streets) {
		/** The street's height at a chunk of the map's own. */
		int street(int x, int z) {
			Integer known = streets.get(key(x, z));
			return known == null ? 64 : known;
		}
	}

	private PerritoPlan() {
	}

	static long key(int x, int z) {
		return x & 0xFFFFFFFFL | (z & 0xFFFFFFFFL) << 32;
	}

	static int x(long key) {
		return (int)key;
	}

	static int z(long key) {
		return (int)(key >> 32);
	}

	/** Null if there is no land in it at all. */
	static Plan plan(Map<Long, Seen> seen) {
		Set<Long> land = land(seen);
		if (land.isEmpty()) {
			return null;
		}
		Set<Long> kept = new HashSet<>();
		for (long at : land) {
			for (int dx = -SHORE; dx <= SHORE; dx++) {
				for (int dz = -SHORE; dz <= SHORE; dz++) {
					long key = key(x(at) + dx, z(at) + dz);
					if (seen.containsKey(key)) {
						kept.add(key);
					}
				}
			}
		}
		int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
		for (long at : kept) {
			minX = Math.min(minX, x(at));
			maxX = Math.max(maxX, x(at));
			minZ = Math.min(minZ, z(at));
			maxZ = Math.max(maxZ, z(at));
		}
		harbours(seen, kept, minX, minZ, maxX, maxZ);
		int dx = WEST - minX, dz = -Math.floorDiv(minZ + maxZ, 2);
		int[] window = window(seen, land, minX, minZ, maxX, maxZ);
		return new Plan(kept, dx, dz, minX + dx, minZ + dz, maxX + dx, maxZ + dz, window[0] + dx, window[1] + dz, streets(seen, land, kept));
	}

	/** The city's land: its biggest piece and any other of some size. */
	private static Set<Long> land(Map<Long, Seen> seen) {
		Set<Long> left = new HashSet<>();
		seen.forEach((at, s) -> {
			if (s.dry() >= DRY) {
				left.add(at);
			}
		});
		List<Set<Long>> pieces = new ArrayList<>();
		int biggest = 0;
		while (!left.isEmpty()) {
			long first = left.iterator().next();
			Set<Long> piece = new HashSet<>();
			Deque<Long> next = new ArrayDeque<>();
			left.remove(first);
			next.add(first);
			while (!next.isEmpty()) {
				long at = next.poll();
				piece.add(at);
				for (int dx = -JOINED; dx <= JOINED; dx++) {
					for (int dz = -JOINED; dz <= JOINED; dz++) {
						long key = key(x(at) + dx, z(at) + dz);
						if (left.remove(key)) {
							next.add(key);
						}
					}
				}
			}
			pieces.add(piece);
			biggest = Math.max(biggest, piece.size());
		}
		Set<Long> land = new HashSet<>();
		for (Set<Long> piece : pieces) {
			if (piece.size() >= biggest * STRAY) {
				land.addAll(piece);
			}
		}
		return land;
	}

	/** Water the open sea can't come to is kept too: every chunk within the bounds that the sea outside can't be reached from. */
	private static void harbours(Map<Long, Seen> seen, Set<Long> kept, int minX, int minZ, int maxX, int maxZ) {
		Set<Long> open = new HashSet<>();
		Deque<Long> next = new ArrayDeque<>();
		for (int x = minX - 1; x <= maxX + 1; x++) {
			for (int z = minZ - 1; z <= maxZ + 1; z++) {
				long key = key(x, z);
				boolean outside = x < minX || x > maxX || z < minZ || z > maxZ;
				if ((outside || !seen.containsKey(key)) && open.add(key)) {
					next.add(key);
				}
			}
		}
		int[][] sides = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
		while (!next.isEmpty()) {
			long at = next.poll();
			for (int[] side : sides) {
				int x = x(at) + side[0], z = z(at) + side[1];
				long key = key(x, z);
				if (x >= minX && x <= maxX && z >= minZ && z <= maxZ && !kept.contains(key) && open.add(key)) {
					next.add(key);
				}
			}
		}
		for (int x = minX; x <= maxX; x++) {
			for (int z = minZ; z <= maxZ; z++) {
				long key = key(x, z);
				if (!open.contains(key) && seen.containsKey(key)) {
					kept.add(key);
				}
			}
		}
	}

	/** The corner of the {@link #WINDOW} with the most city in it. */
	private static int[] window(Map<Long, Seen> seen, Set<Long> land, int minX, int minZ, int maxX, int maxZ) {
		int w = maxX - minX + 1, h = maxZ - minZ + 1;
		long[][] sum = new long[w + 1][h + 1];
		for (int x = 0; x < w; x++) {
			for (int z = 0; z < h; z++) {
				long key = key(minX + x, minZ + z);
				Seen s = land.contains(key) ? seen.get(key) : null;
				sum[x + 1][z + 1] = sum[x][z + 1] + sum[x + 1][z] - sum[x][z] + (s == null ? 0 : s.dry() + TALL * s.tall());
			}
		}
		int[] best = {minX - Math.max(0, (WINDOW - w) / 2), minZ - Math.max(0, (WINDOW - h) / 2)};
		long most = -1;
		for (int x = 0; x <= Math.max(0, w - WINDOW); x++) {
			for (int z = 0; z <= Math.max(0, h - WINDOW); z++) {
				int tx = Math.min(w, x + WINDOW), tz = Math.min(h, z + WINDOW);
				long score = sum[tx][tz] - sum[x][tz] - sum[tx][z] + sum[x][z];
				if (score > most) {
					most = score;
					best = new int[] {w > WINDOW ? minX + x : best[0], h > WINDOW ? minZ + z : best[1]};
				}
			}
		}
		return best;
	}

	/**
	 * How high the street is at each kept chunk: the middle of the low ground round about (a tower filling a chunk to its sides
	 * would pass for a hill by itself), or the chunk's own low ground where that is a hill's.
	 */
	private static Map<Long, Integer> streets(Map<Long, Seen> seen, Set<Long> land, Set<Long> kept) {
		Map<Long, Integer> streets = new HashMap<>();
		int[] lows = new int[49];
		for (long at : kept) {
			int n = 0, own = Integer.MAX_VALUE;
			for (int dx = -3; dx <= 3; dx++) {
				for (int dz = -3; dz <= 3; dz++) {
					long key = key(x(at) + dx, z(at) + dz);
					if (land.contains(key)) {
						int low = seen.get(key).low();
						lows[n++] = low;
						if (Math.abs(dx) <= 1 && Math.abs(dz) <= 1) {
							own = Math.min(own, low);
						}
					}
				}
			}
			if (n > 0) {
				Arrays.sort(lows, 0, n);
				streets.put(at, own == Integer.MAX_VALUE ? lows[n / 2] : Math.max(lows[n / 2], own));
			}
		}
		return streets;
	}
}
