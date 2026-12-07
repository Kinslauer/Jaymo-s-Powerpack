package com.jaymoskingdoms;

import io.github.profetgit.countryroads.world.VillageOracle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.level.ChunkPos;

/**
 * Country Roads' "which villages stand in this box?" ({@code VillageOracle.find}) answered from 512-block tiles, each
 * looked through once, instead of every village spot in the box being looked up again for every question.
 *
 * <p>Planning a region's roads asks it for every pair of villages 1,200 to 2,000 blocks apart, whether a shorter way round
 * already joins them ({@code RoadNetwork.isLink}), over a box about 8,000 blocks across. Each time {@code find} went through
 * every spot each village kind could stand on in that box: thousands of lookups a pair, thousands of pairs a region. On the
 * Deck that was minutes a region, and the thread dumps of the 2026-12-02, 12-04 and 12-06 freezes all caught a planning
 * thread in those lookups. Now a box is the tiles it covers, each tile's villages found once (by {@code find} itself, over
 * the tile) and kept, then filtered to the box and sorted as {@code find} sorts them: the same villages in the same order.
 *
 * <p>Only for big boxes ({@link #MIN_TILED}): a tile can reach up to 31 chunks past a box, and those spots are worked out
 * too, which for a small box (the 25-chunk ones asked while chunks are made) would be more work, not less.
 */
public final class CountryRoadsVillageTiles {
	/** A tile's side, in chunks: one of Country Roads' road regions (512 blocks). */
	private static final int TILE = 32;
	/** The smallest box side, in chunks, answered from tiles; smaller ones are worked out as Country Roads does. */
	private static final int MIN_TILED = 128;
	/** True while a tile is being found by {@code find} itself, which must then run as it is. */
	private static final ThreadLocal<Boolean> FILLING = ThreadLocal.withInitial(() -> Boolean.FALSE);
	private static final Comparator<VillageOracle.Village> FIND_ORDER = Comparator
		.<VillageOracle.Village>comparingInt(v -> v.chunk().x()).thenComparingInt(v -> v.chunk().z());

	private CountryRoadsVillageTiles() {
	}

	/** Whether {@code find} over this box should be answered from {@code tiles} (false: let it run as it is). */
	public static boolean tiled(int minCx, int minCz, int maxCx, int maxCz) {
		return !FILLING.get() && maxCx - minCx + 1 >= MIN_TILED && maxCz - minCz + 1 >= MIN_TILED;
	}

	/** The villages {@code oracle.find} gives for this box, from {@code tiles} (this oracle's, by packed tile position). */
	public static List<VillageOracle.Village> find(VillageOracle oracle, ConcurrentHashMap<Long, List<VillageOracle.Village>> tiles,
		int minCx, int minCz, int maxCx, int maxCz) {
		List<VillageOracle.Village> out = new ArrayList<>();
		for (int tx = Math.floorDiv(minCx, TILE); tx <= Math.floorDiv(maxCx, TILE); tx++) {
			for (int tz = Math.floorDiv(minCz, TILE); tz <= Math.floorDiv(maxCz, TILE); tz++) {
				for (VillageOracle.Village v : tile(oracle, tiles, tx, tz)) {
					ChunkPos c = v.chunk();
					if (c.x() >= minCx && c.x() <= maxCx && c.z() >= minCz && c.z() <= maxCz) {
						out.add(v);
					}
				}
			}
		}
		// (stable, as find's own sort: villages of one chunk keep their kinds' order)
		out.sort(FIND_ORDER);
		return out;
	}

	private static List<VillageOracle.Village> tile(VillageOracle oracle, ConcurrentHashMap<Long, List<VillageOracle.Village>> tiles,
		int tx, int tz) {
		long key = ChunkPos.pack(tx, tz);
		List<VillageOracle.Village> found = tiles.get(key);
		if (found != null) {
			return found;
		}
		// found outside the map's lock: finding a tile can take a while, and must not hold up other tiles in its bucket
		boolean was = FILLING.get();
		FILLING.set(Boolean.TRUE);
		try {
			found = List.copyOf(oracle.find(tx * TILE, tz * TILE, tx * TILE + TILE - 1, tz * TILE + TILE - 1));
		} finally {
			FILLING.set(was);
		}
		List<VillageOracle.Village> had = tiles.putIfAbsent(key, found);
		return had != null ? had : found;
	}
}
