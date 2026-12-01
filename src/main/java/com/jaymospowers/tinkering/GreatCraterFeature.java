package com.jaymospowers.tinkering;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;

/**
 * A great crater (Black Panther port, row D2; ported in idea from the Black Panther Mod's asteroid crater, Riley, CC0 1.0): the
 * old wound of a star far bigger than the ones that fall now ({@code xenoform.FallingStars}). A wide bowl, long cooled, lined
 * with blackstone, tuff and coarse earth under a lip of thrown-up debris. Crystal spires of amethyst have grown up out of its
 * floor round dark seeds of {@link StarMetals#GLIMMER_ORE glimmer ore}, and at its heart the meteor stone still sits half sunk,
 * crying obsidian and blackstone round one {@link StarMetals#NULL_IRON_HEART null iron heart}.
 *
 * <p>Placed very rarely on the overworld surface ({@code worldgen/placed_feature/great_crater.json}). Like the web crater it
 * refuses water, steep ground and anything that isn't natural ground, so it stays out of villages and structures. Everything it
 * touches lies within {@link #REACH} of its centre, inside the 3x3 chunks a feature may write to.
 */
public record GreatCraterFeature() implements Feature {
	public static final MapCodec<GreatCraterFeature> CODEC = MapCodec.unit(GreatCraterFeature::new);

	/** The bowl's radius range, how deep its middle is, and the widths of the lip and the scorched ring round it. */
	public static final double MIN_RADIUS = 8.0, MAX_RADIUS = 10.0;
	public static final int DEPTH = 5;
	public static final double RIM_WIDTH = 2.0, SCORCH_WIDTH = 2.0;
	/** Nothing is touched further out than this (blocks). */
	public static final int REACH = 14;
	/** The ground under the bowl and lip may vary this much from the centre's height, at most. */
	public static final int MAX_SLOPE = 4;
	/** The crystal spires: how many, how tall (blocks), and how many glimmer seeds each holds at most. */
	public static final int SPIRES_MIN = 4, SPIRES_MAX = 7, SPIRE_MIN_HEIGHT = 4, SPIRE_MAX_HEIGHT = 9, SEEDS_MAX = 2;
	/** How ragged the edges are (blocks). */
	private static final double EDGE_WOBBLE = 0.9;

	@Override
	public MapCodec<GreatCraterFeature> codec() {
		return CODEC;
	}

	@Override
	public boolean place(WorldGenLevel level, ChunkGenerator chunkGenerator, RandomSource random, BlockPos origin) {
		return carve(level, random, origin, true);
	}

	/** Makes a great crater round {@code origin}'s column; {@code worldgen} checks the site first. */
	public static boolean carve(WorldGenLevel level, RandomSource random, BlockPos origin, boolean worldgen) {
		if (StarMetals.NULL_IRON_HEART == null) {
			return false;
		}
		double radius = MIN_RADIUS + random.nextDouble() * (MAX_RADIUS - MIN_RADIUS);
		int cx = origin.getX(), cz = origin.getZ();
		int cy = worldgen ? groundY(level, cx, cz, true) : origin.getY();
		int reach = Math.min(REACH, Mth.ceil(radius + RIM_WIDTH + SCORCH_WIDTH));
		int size = reach * 2 + 1;
		int[] ground = new int[size * size];
		double[] distance = new double[size * size];
		// survey: refuse water, steep ground and anything built
		for (int dx = -reach; dx <= reach; dx++) {
			for (int dz = -reach; dz <= reach; dz++) {
				int i = (dx + reach) * size + dz + reach;
				double d = Math.sqrt(dx * dx + dz * dz) + (random.nextDouble() - 0.5) * EDGE_WOBBLE;
				distance[i] = d;
				if (d > radius + RIM_WIDTH + SCORCH_WIDTH) {
					continue;
				}
				int x = cx + dx, z = cz + dz;
				int g = groundY(level, x, z, worldgen);
				ground[i] = g;
				if (!worldgen) {
					continue;
				}
				BlockPos top = new BlockPos(x, g, z);
				if (!level.ensureCanWrite(top) || !level.getFluidState(top).isEmpty() || !level.getFluidState(top.above()).isEmpty()) {
					return false;
				}
				if (d <= radius + RIM_WIDTH) {
					if (Math.abs(g - cy) > MAX_SLOPE) {
						return false;
					}
					for (int y = Math.min(g, cy) - DEPTH - 2; y <= Math.max(g, cy) + 3; y++) {
						BlockPos p = new BlockPos(x, y, z);
						if (!natural(level.getBlockState(p)) || level.getBlockEntity(p) != null) {
							return false;
						}
					}
				}
			}
		}
		int flags = worldgen ? Block.UPDATE_CLIENTS : Block.UPDATE_ALL;
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		int[] floorAt = new int[size * size];
		for (int dx = -reach; dx <= reach; dx++) {
			for (int dz = -reach; dz <= reach; dz++) {
				int i = (dx + reach) * size + dz + reach;
				double d = distance[i];
				int x = cx + dx, z = cz + dz;
				int g = ground[i];
				if (d <= radius) {
					// the bowl, long cooled
					double t = d / radius;
					int depth = (int)Math.round(DEPTH * (1.0 - t * t));
					int floor = Math.min(g, cy - depth);
					floorAt[i] = floor;
					for (int y = floor + 1; y <= Math.max(g, cy) + 5; y++) {
						p.set(x, y, z);
						BlockState state = level.getBlockState(p);
						if (!state.isAir() && natural(state)) {
							level.setBlock(p, Blocks.AIR.defaultBlockState(), flags);
						}
					}
					put(level, p.set(x, floor, z), floorBlock(t, random), flags);
					put(level, p.set(x, floor - 1, z), random.nextFloat() < 0.6F ? Blocks.BLACKSTONE.defaultBlockState() : Blocks.TUFF.defaultBlockState(), flags);
				} else if (d <= radius + RIM_WIDTH) {
					// the lip of thrown-up debris, grown over a little since
					put(level, p.set(x, g, z), random.nextFloat() < 0.5F ? Blocks.COARSE_DIRT.defaultBlockState()
						: random.nextFloat() < 0.5F ? Blocks.TUFF.defaultBlockState() : Blocks.BLACKSTONE.defaultBlockState(), flags);
					p.set(x, g + 1, z);
					if (random.nextFloat() < 0.4F && cover(level.getBlockState(p))) {
						level.setBlock(p, random.nextFloat() < 0.6F ? Blocks.COARSE_DIRT.defaultBlockState() : Blocks.TUFF.defaultBlockState(), flags);
					} else {
						clearCover(level, p, flags);
					}
				} else if (d <= radius + RIM_WIDTH + SCORCH_WIDTH) {
					// the old scorch, mostly healed
					double fade = 1.0 - (d - radius - RIM_WIDTH) / SCORCH_WIDTH;
					p.set(x, g, z);
					if (random.nextDouble() < fade * 0.4 && level.getBlockState(p).is(BlockTags.DIRT)) {
						level.setBlock(p, Blocks.COARSE_DIRT.defaultBlockState(), flags);
					}
				}
			}
		}
		// the crystal spires, out from the middle
		int spires = SPIRES_MIN + random.nextInt(SPIRES_MAX - SPIRES_MIN + 1);
		double turn = random.nextDouble() * Math.PI * 2.0;
		for (int s = 0; s < spires; s++) {
			double angle = turn + s * Math.PI * 2.0 / spires + (random.nextDouble() - 0.5) * 0.5;
			double out = radius * (0.4 + random.nextDouble() * 0.4);
			int dx = (int)Math.round(Math.cos(angle) * out), dz = (int)Math.round(Math.sin(angle) * out);
			int i = (dx + reach) * size + dz + reach;
			if (Math.abs(dx) > reach || Math.abs(dz) > reach || distance[i] > radius) {
				continue;
			}
			spire(level, random, new BlockPos(cx + dx, floorAt[i] + 1, cz + dz), flags);
		}
		// the meteor stone, half sunk at the heart, with the null iron heart inside it
		BlockPos heart = new BlockPos(cx, cy - DEPTH + 1, cz);
		for (int dx = -1; dx <= 1; dx++) {
			for (int dy = -1; dy <= 1; dy++) {
				for (int dz = -1; dz <= 1; dz++) {
					if (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) == 3 && random.nextFloat() < 0.6F) {
						continue;
					}
					p.set(heart.getX() + dx, heart.getY() + dy, heart.getZ() + dz);
					BlockState stone = dx == 0 && dy == 0 && dz == 0 ? StarMetals.NULL_IRON_HEART.defaultBlockState()
						: random.nextFloat() < 0.3F ? Blocks.CRYING_OBSIDIAN.defaultBlockState()
						: random.nextFloat() < 0.5F ? Blocks.OBSIDIAN.defaultBlockState() : Blocks.BLACKSTONE.defaultBlockState();
					level.setBlock(p, stone, flags);
				}
			}
		}
		return true;
	}

	/** One crystal spire: a calcite foot, an amethyst column narrowing to a point, glimmer seeds in its lower half, a bud on top. */
	private static void spire(WorldGenLevel level, RandomSource random, BlockPos foot, int flags) {
		int height = SPIRE_MIN_HEIGHT + random.nextInt(SPIRE_MAX_HEIGHT - SPIRE_MIN_HEIGHT + 1);
		boolean wide = height >= 7;
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		level.setBlock(p.set(foot.below()), Blocks.CALCITE.defaultBlockState(), flags);
		int seeds = 1 + random.nextInt(SEEDS_MAX);
		for (int y = 0; y < height; y++) {
			boolean seed = y > 0 && y <= height / 2 && seeds > 0 && random.nextFloat() < 0.5F;
			if (seed) {
				seeds--;
			}
			level.setBlock(p.set(foot.getX(), foot.getY() + y, foot.getZ()),
				seed ? StarMetals.GLIMMER_ORE.defaultBlockState() : Blocks.AMETHYST_BLOCK.defaultBlockState(), flags);
			// the wide ones are thick at the foot: a collar of crystal and calcite round the lowest blocks
			if (wide && y < height / 3) {
				for (Direction d : Direction.Plane.HORIZONTAL) {
					if (random.nextFloat() < 0.75F) {
						BlockPos side = p.set(foot.getX() + d.getStepX(), foot.getY() + y, foot.getZ() + d.getStepZ()).immutable();
						if (cover(level.getBlockState(side))) {
							level.setBlock(side, y == 0 && random.nextBoolean() ? Blocks.CALCITE.defaultBlockState() : Blocks.AMETHYST_BLOCK.defaultBlockState(), flags);
						}
					}
				}
			}
		}
		if (seeds > 0) {
			// every spire has at least one seed: the one left goes in its foot
			level.setBlock(p.set(foot.getX(), foot.getY(), foot.getZ()), StarMetals.GLIMMER_ORE.defaultBlockState(), flags);
		}
		BlockPos tip = foot.above(height);
		if (cover(level.getBlockState(tip))) {
			level.setBlock(tip, Blocks.AMETHYST_CLUSTER.defaultBlockState().setValue(AmethystClusterBlock.FACING, Direction.UP), flags);
		}
	}

	private static BlockState floorBlock(double t, RandomSource random) {
		float r = random.nextFloat();
		if (t < 0.4) {
			return r < 0.45F ? Blocks.BLACKSTONE.defaultBlockState() : r < 0.75F ? Blocks.TUFF.defaultBlockState() : Blocks.CALCITE.defaultBlockState();
		}
		return r < 0.4F ? Blocks.COARSE_DIRT.defaultBlockState() : r < 0.7F ? Blocks.TUFF.defaultBlockState() : r < 0.9F ? Blocks.BLACKSTONE.defaultBlockState()
			: Blocks.GRAVEL.defaultBlockState();
	}

	/** Sets a block, but only over natural ground. */
	private static void put(WorldGenLevel level, BlockPos pos, BlockState state, int flags) {
		if (natural(level.getBlockState(pos))) {
			level.setBlock(pos, state, flags);
		}
	}

	private static void clearCover(WorldGenLevel level, BlockPos pos, int flags) {
		BlockState state = level.getBlockState(pos);
		if (!state.isAir() && cover(state) && state.getFluidState().isEmpty()) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), flags);
		}
	}

	/** The ground block of a column: the top solid block, under any plants, snow and leaves. */
	private static int groundY(WorldGenLevel level, int x, int z, boolean worldgen) {
		int y = level.getHeight(worldgen ? Heightmap.Types.OCEAN_FLOOR_WG : Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, y, z);
		int min = level.getMinY();
		while (y > min && cover(level.getBlockState(p.setY(y)))) {
			y--;
		}
		return y;
	}

	/** Lying on top of the ground: air, plants, snow layers, leaves. */
	private static boolean cover(BlockState state) {
		return state.isAir() || state.is(BlockTags.LEAVES) || state.is(BlockTags.REPLACEABLE_BY_TREES) || state.is(Blocks.SNOW)
			|| state.canBeReplaced() && state.getFluidState().isEmpty();
	}

	/** Natural ground (and what grows on it): the only things a crater will dig through. */
	private static boolean natural(BlockState state) {
		return cover(state) || state.is(BlockTags.DIRT) || state.is(BlockTags.SAND) || state.is(BlockTags.BASE_STONE_OVERWORLD)
			|| state.is(BlockTags.TERRACOTTA) || state.is(BlockTags.SNOW) || state.is(Blocks.GRAVEL) || state.is(Blocks.CLAY)
			|| state.is(Blocks.SANDSTONE) || state.is(Blocks.RED_SANDSTONE) || state.is(Blocks.PACKED_ICE) || state.is(Blocks.ICE)
			|| state.is(Blocks.COARSE_DIRT) || state.is(Blocks.BLACKSTONE) || state.is(Blocks.TUFF) || state.is(Blocks.CALCITE);
	}
}
