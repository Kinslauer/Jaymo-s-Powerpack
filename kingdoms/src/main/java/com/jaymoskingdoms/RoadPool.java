package com.jaymoskingdoms;

import net.fabricmc.loader.api.FabricLoader;

/**
 * Which kind of road leaves a village (Andy, 2026-12-01: Country Roads "add it to the pool of roads that can spawn so none
 * overlap"). Two mods lay roads from villages as the world generates: Country Roads joins village to village, and Moog's
 * Paths lays roads out of a village into the country. With both at every village, roads ran side by side out of the same
 * town. So each village spot draws one, like the shared village pool draws one town: about half get Country Roads (and
 * only those are joined by its roads, mixin/countryroads), the rest keep Moog's Paths' village roads (mixin/moogspaths).
 * Moog's Paths' other roads (to ATi compounds, Grim Kingdoms keeps, houses, temples, witch huts) aren't villages and stay
 * as they are. The draw is a fixed hash of the world seed and the village's start chunk, so both mods agree on every spot
 * without talking to each other. Without Country Roads every village keeps Moog's Paths.
 */
public final class RoadPool {
	/** Whether Country Roads is in the game. */
	public static final boolean COUNTRY_ROADS = FabricLoader.getInstance().isModLoaded("countryroads");

	/**
	 * Whether Country Roads only plans its roads (Andy, 2026-12-06, docs/RoadBuilders-Plan.md): it paints nothing as the
	 * world generates or loads (mixin/countryroads, the PlanOnly mixins), so no chunk worker ever waits on a road plan,
	 * and the King's Roads that take its routes are paved by Kingdoms (Roads). {@code -Djaymoskingdoms.countryRoadsPaint=true}
	 * gives Country Roads its painting back.
	 */
	public static final boolean PLAN_ONLY = COUNTRY_ROADS && !Boolean.getBoolean("jaymoskingdoms.countryRoadsPaint");

	/**
	 * Whether Moog's Paths lays no village roads at all (Andy, 2026-12-06: the Moog's Paths villages' roads are crew-built
	 * too). Its village networks ({@link #villageNetwork}) are dropped as the world generates and loads
	 * ({@code mixin/moogspaths/PathsRoadPoolMixin}), so a village's roads are its King's Roads, which Kingdoms plans
	 * between towns (Roads). Its other roads (to compounds, keeps, houses, temples, witch huts, and its wild trails) stay.
	 * {@code -Djaymoskingdoms.moogsVillageRoads=true} gives them back.
	 */
	public static final boolean MOOGS_VILLAGES_BUILT = FabricLoader.getInstance().isModLoaded("moogs_paths")
		&& !Boolean.getBoolean("jaymoskingdoms.moogsVillageRoads");

	/** Out of 100 village spots, how many draw Country Roads. */
	static final int COUNTRY_SHARE = 50;

	private RoadPool() {
	}

	/** Whether the village that starts in chunk ({@code chunkX}, {@code chunkZ}) of a world with {@code seed} has Country Roads' roads. */
	public static boolean countryRoads(long seed, int chunkX, int chunkZ) {
		if (!COUNTRY_ROADS) {
			return false;
		}
		long h = seed ^ 0x5DEECE66DL ^ chunkX * 0x9E3779B97F4A7C15L ^ chunkZ * 0xC2B2AE3D27D4EB4FL;
		h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
		h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
		h ^= h >>> 31;
		return Math.floorMod(h, 100) < COUNTRY_SHARE;
	}

	/** One of Moog's Paths' networks that start at villages (its own and ours, data/jaymoskingdoms/moogs_paths). */
	public static boolean villageNetwork(String networkPath) {
		return networkPath.startsWith("village_road");
	}
}
