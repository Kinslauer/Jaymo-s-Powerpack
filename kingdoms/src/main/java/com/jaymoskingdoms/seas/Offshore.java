package com.jaymoskingdoms.seas;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayDeque;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;

/**
 * How far out to sea a place lies, read from the world's own continent noise (the same number that decided, when the
 * land was made, whether it would be sea, coast or land): so it costs no chunk loading, and it knows an island from a
 * cape before anyone has sailed there.
 */
public final class Offshore {
	/** Continentalness: below this is sea (the game's own line between ocean and coast), below this deep sea. */
	public static final float SEA = -0.19F, DEEP = -0.455F;
	/** Below this it is as far out as it gets (for {@link #far}). */
	public static final float OPEN = -0.6F;
	/** Above this the land is land, not shore (the game's inland line). */
	public static final float LAND = -0.11F;
	/**
	 * An island: land here, and sea all round at one of these distances (blocks), checked at least this many points
	 * round (one every {@link #ISLAND_SPACING} blocks on a big ring), all but {@link #ISLAND_GAPS} of them sea (a reef or
	 * a skerry on the ring doesn't join it to a continent).
	 */
	static final int[] ISLAND_RINGS = {96, 160, 256, 384, 512};
	static final int ISLAND_POINTS = 12, ISLAND_SPACING = 48, ISLAND_GAPS = 2;
	/** By the ground itself ({@link #island(ChunkGenerator, LevelHeightAccessor, RandomState, int, int)}): sea all round at one of these (blocks). */
	static final int[] SHORE_RINGS = {64, 128, 192, 256, 320, 384};
	/** How far apart an island's ground is read to measure it across ({@link #narrow}), and the ways it's followed. */
	static final int ACROSS_STEP = 32;
	private static final int[][] STEPS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

	private Offshore() {
	}

	/** The continentalness at block (x, z) of {@code state}'s world (negative is sea). */
	public static float continentalness(RandomState state, int x, int z) {
		Climate.Sampler sampler = state.createClimateSampler(SamplerContext.EMPTY_UNCACHED);
		return Climate.unquantizeCoord(sampler.sample(x >> 2, 0, z >> 2).continentalness());
	}

	public static float continentalness(Climate.Sampler sampler, int x, int z) {
		return Climate.unquantizeCoord(sampler.sample(x >> 2, 0, z >> 2).continentalness());
	}

	public static float continentalness(ServerLevel level, int x, int z) {
		return continentalness(level.getChunkSource().randomState(), x, z);
	}

	/** How far out (x, z) is, 0 (at the coast or ashore) to 1 (open ocean). */
	public static float far(ServerLevel level, int x, int z) {
		return far(continentalness(level, x, z));
	}

	/**
	 * Whether (x, z) is on an island: land (or its shore) here, and open sea all the way round at one of
	 * {@link #ISLAND_RINGS}' distances.
	 */
	public static boolean island(Climate.Sampler sampler, int x, int z) {
		if (Climate.unquantizeCoord(sampler.sample(x >> 2, 0, z >> 2).continentalness()) < SEA) {
			return false;
		}
		for (int r : ISLAND_RINGS) {
			int points = Math.max(ISLAND_POINTS, (int)Math.ceil(Math.PI * 2.0 * r / ISLAND_SPACING)), land = 0;
			for (int i = 0; i < points && land <= ISLAND_GAPS; i++) {
				double a = Math.PI * 2.0 * i / points;
				int px = x + (int)Math.round(Math.cos(a) * r), pz = z + (int)Math.round(Math.sin(a) * r);
				if (Climate.unquantizeCoord(sampler.sample(px >> 2, 0, pz >> 2).continentalness()) >= SEA) {
					land++;
				}
			}
			if (land <= ISLAND_GAPS) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether (x, z) is on an island by the ground itself: dry land here (above the sea's level, as the higher sea stands
	 * in a world made with it), and under the sea all round at one of {@link #SHORE_RINGS}' distances (all but
	 * {@link #ISLAND_GAPS} of {@link #ISLAND_POINTS} points). Reads the ground's shape only, so nothing is loaded; a hill
	 * the risen sea cut off counts as much as an island the continent noise made. Costs up to a few dozen height reads.
	 */
	public static boolean island(ChunkGenerator generator, LevelHeightAccessor heights, RandomState state, int x, int z) {
		return island(dry(generator, heights, state), x, z);
	}

	/** Whether the ground at a spot stands above the sea. */
	@FunctionalInterface
	public interface Dry {
		boolean at(int x, int z);
	}

	/** The ground's own shape ({@code generator}'s, before anything is built on it): nothing is loaded. */
	public static Dry dry(ChunkGenerator generator, LevelHeightAccessor heights, RandomState state) {
		int sea = generator.getSeaLevel();
		return (x, z) -> generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, heights, state) >= sea;
	}

	/** {@link #island(ChunkGenerator, LevelHeightAccessor, RandomState, int, int)}, on the ground {@code dry}. */
	public static boolean island(Dry dry, int x, int z) {
		if (!dry.at(x, z)) {
			return false;
		}
		for (int r : SHORE_RINGS) {
			int land = 0;
			for (int i = 0; i < ISLAND_POINTS && land <= ISLAND_GAPS; i++) {
				double a = Math.PI * 2.0 * i / ISLAND_POINTS;
				int px = x + (int)Math.round(Math.cos(a) * r), pz = z + (int)Math.round(Math.sin(a) * r);
				if (dry.at(px, pz)) {
					land++;
				}
			}
			if (land <= ISLAND_GAPS) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether the dry ground (x, z) stands on is less than {@code least} blocks across, both ways along the map: followed
	 * outward from there every {@link #ACROSS_STEP} blocks, until it runs out or reaches that far. For ground known to be
	 * an island ({@link #island(Dry, int, int)}): inland, a loop of river would end it too. Costs a few hundred reads at most.
	 */
	public static boolean narrow(Dry dry, int x, int z, int least) {
		LongOpenHashSet seen = new LongOpenHashSet();
		ArrayDeque<int[]> open = new ArrayDeque<>();
		seen.add(0L);
		open.add(new int[] {0, 0});
		int minX = 0, maxX = 0, minZ = 0, maxZ = 0;
		while (!open.isEmpty()) {
			int[] at = open.poll();
			for (int[] step : STEPS) {
				int cx = at[0] + step[0], cz = at[1] + step[1];
				if (!seen.add(ChunkPos.pack(cx, cz)) || !dry.at(x + cx * ACROSS_STEP, z + cz * ACROSS_STEP)) {
					continue;
				}
				minX = Math.min(minX, cx);
				maxX = Math.max(maxX, cx);
				minZ = Math.min(minZ, cz);
				maxZ = Math.max(maxZ, cz);
				if ((Math.max(maxX - minX, maxZ - minZ) + 1) * ACROSS_STEP >= least) {
					return false;
				}
				open.add(new int[] {cx, cz});
			}
		}
		return true;
	}

	public static boolean island(ServerLevel level, int x, int z) {
		// (the Overworld's own ground in a One Dimension world, not the clouds over it)
		com.jaymoskingdoms.Stacked.Ground ground = com.jaymoskingdoms.Stacked.overworldGround(level);
		return island(ground.generator(), ground.heights(), ground.randomState(), x, z);
	}

	public static boolean island(RandomState state, int x, int z) {
		return island(state.createClimateSampler(SamplerContext.EMPTY_UNCACHED), x, z);
	}

	/** How far out a continentalness {@code c} is, 0 (coast) to 1 (open ocean). */
	public static float far(float c) {
		return Mth.clamp((SEA - c) / (SEA - OPEN), 0.0F, 1.0F);
	}

	/** The highest continentalness round (x, z) at {@link #ISLAND_RINGS}' middle distance: the nearest the land comes. */
	public static float ringContinentalness(Climate.Sampler sampler, int x, int z) {
		int r = ISLAND_RINGS[1];
		float most = -2.0F;
		for (int i = 0; i < ISLAND_POINTS; i++) {
			double a = Math.PI * 2.0 * i / ISLAND_POINTS;
			int px = x + (int)Math.round(Math.cos(a) * r), pz = z + (int)Math.round(Math.sin(a) * r);
			most = Math.max(most, Climate.unquantizeCoord(sampler.sample(px >> 2, 0, pz >> 2).continentalness()));
		}
		return most;
	}
}
