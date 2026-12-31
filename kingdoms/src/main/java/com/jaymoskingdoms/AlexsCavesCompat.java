package com.jaymoskingdoms;

import com.jaymoskingdoms.monsters.BurningBeast;
import com.jaymoskingdoms.seas.Mohknee;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.QuartPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Alex's Caves Continued (LGPL-3.0, shipped unchanged) hides six cave biomes under the Overworld. Andy (2026-11-24):
 * "the cave maps should lead to places like mohknee"; the cave biomes sit mostly under far lands like Mohknee, so its
 * maps send travellers there. Its biomes are laid out in round cells (a Voronoi grid, one biome per cell, about
 * {@code cave_biome_mean_separation} apart); {@code mixin/alexscaves/CaveBiomePlacementMixin} asks {@link #keeps} about
 * each cell before its biome is allowed in:
 * <ul>
 * <li>under Mohknee and the deep sea round it (out to {@link Mohknee#edge()}) every cell keeps its biome, so the
 * Abyssal Chasm lies under the crossing and the other four under the land and its islands, wherever Alex's own climate
 * rules allow them;</li>
 * <li>the home continent keeps none within {@link #HOME} blocks of the world's middle;</li>
 * <li>past that, one cell in {@link #FAR_KEEP} keeps its biome, so the other far reaches of the world have a few;</li>
 * <li>the Primordial Caves are never kept in the Overworld: they lie under the Verdant World instead, and larger
 * ({@link PrimordialVerdant}).</li>
 * </ul>
 * Its cave maps search a square spiral: {@code cave_map_search_attempts} steps of {@code cave_map_search_width} blocks,
 * reaching about sqrt(attempts) x width blocks out. Alex's defaults (128000 steps of 64, about 23000 blocks) fall short
 * of Mohknee's land, so while both are still the defaults they become {@link #MAP_ATTEMPTS} steps of {@link #MAP_WIDTH}
 * once the server is up: about 35000 blocks, as far as the 300000 steps of 64 used before, in a quarter of the steps.
 * The search runs on the server thread, using every tick's spare time (at least 10 ms a tick) until it is done (Andy's
 * optimization pick, 2026-12-18), so fewer steps means less of the server's time for each map. A step of 128 blocks
 * still lands in every cave biome (about 300 blocks across, {@code cave_biome_mean_width}). Width is read once, the first
 * time a map is used, which is after the server starts. Only new chunks are affected.
 */
public final class AlexsCavesCompat {
	public static final String MOD_ID = "alexscaves";
	/** No cave biome on the home continent within this many blocks of the world's middle (Mohknee's reach aside). */
	public static final int HOME = 24000;
	/** Past {@link #HOME}, one cell in this many keeps its cave biome. */
	public static final int FAR_KEEP = 2;
	/** Alex's own default for cave_map_search_attempts, and what it becomes here. */
	public static final int MAP_ATTEMPTS_DEFAULT = 128000, MAP_ATTEMPTS = 75000;
	/** What this used to raise it to (with Alex's width); a config file may still hold it, and it's ours to change. */
	private static final int MAP_ATTEMPTS_BEFORE = 300000;
	/** Alex's own default for cave_map_search_width (blocks per step), and what it becomes here. */
	public static final int MAP_WIDTH_DEFAULT = 64, MAP_WIDTH = 128;

	private AlexsCavesCompat() {
	}

	public static void register() {
		if (!FabricLoader.getInstance().isModLoaded(MOD_ID)) {
			return;
		}
		ServerLifecycleEvents.SERVER_STARTED.register(server -> longerMaps());
		BurningBeast.register();
		ToxicCaves.register();
		com.jaymoskingdoms.deep.Deeps.registerRising();
		RubberNewborns.register();
		PrimordialVerdant.register();
	}

	/**
	 * Whether the cave biome cell whose middle is {@code centre} (quart coordinates, as Alex's gives it) keeps its biome
	 * in the Overworld. {@code biome} is the biome's place in Alex's list, mixed into the one-in-{@link #FAR_KEEP} pick.
	 */
	public static boolean keeps(Vec3 centre, int biome) {
		if (biome == PrimordialVerdant.PRIMORDIAL_OFFSET) {
			return false;
		}
		int x = QuartPos.toBlock(Mth.floor(centre.x)), z = QuartPos.toBlock(Mth.floor(centre.z));
		if (Mohknee.distance(x, z) < Mohknee.edge()) {
			return true;
		}
		if ((double)x * x + (double)z * z < (double)HOME * HOME) {
			return false;
		}
		long h = Mth.getSeed(Mth.floor(centre.x), biome, Mth.floor(centre.z));
		return Math.floorMod(h >>> 16, FAR_KEEP) == 0;
	}

	private static void longerMaps() {
		try {
			var config = com.github.alexmodguy.alexscaves.AlexsCaves.COMMON_CONFIG;
			if ((config.caveMapSearchAttempts.get() == MAP_ATTEMPTS_DEFAULT || config.caveMapSearchAttempts.get() == MAP_ATTEMPTS_BEFORE)
				&& config.caveMapSearchWidth.get() == MAP_WIDTH_DEFAULT) {
				config.caveMapSearchWidth.set(MAP_WIDTH);
				config.caveMapSearchAttempts.set(MAP_ATTEMPTS);
			}
		} catch (RuntimeException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Could not lengthen Alex's Caves' cave map search", e);
		}
	}
}
