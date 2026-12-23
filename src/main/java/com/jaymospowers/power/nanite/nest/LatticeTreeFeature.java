package com.jaymospowers.power.nanite.nest;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;

/**
 * What a Lattice Seedling grows into, and nothing else does: a tree grown by nanites, not wood. A trunk of glowing Lattice 5
 * to 7 blocks tall, branches that go straight out and turn straight up at right angles, and cube-cluster canopies of
 * Glimleaf at their ends and on top. The ground it stands on stays as it was: nothing spreads from it.
 */
public record LatticeTreeFeature() implements Feature {
	public static final MapCodec<LatticeTreeFeature> CODEC = MapCodec.unit(LatticeTreeFeature::new);

	@Override
	public MapCodec<LatticeTreeFeature> codec() {
		return CODEC;
	}

	@Override
	public boolean place(final WorldGenLevel level, final ChunkGenerator chunkGenerator, final RandomSource random, final BlockPos origin) {
		if (!ground(level.getBlockState(origin.below()))) {
			return false;
		}
		final int height = 5 + random.nextInt(3);
		for (int y = 0; y <= height + 2; y++) {
			if (!free(level, origin.above(y)) && !(y == 0 && level.getBlockState(origin).is(NestBlocks.LATTICE_SEEDLING))) {
				return false;
			}
		}
		for (int y = 0; y < height; y++) {
			level.setBlock(origin.above(y), NestBlocks.LATTICE.defaultBlockState(), 2);
		}
		// branches: out, then up, a canopy at the end of each
		final int branches = 2 + random.nextInt(2);
		Direction last = null;
		for (int b = 0; b < branches; b++) {
			Direction way = Direction.Plane.HORIZONTAL.getRandomDirection(random);
			if (way == last) {
				way = way.getClockWise();
			}
			last = way;
			final int from = 2 + random.nextInt(Math.max(1, height - 3));
			final int out = 2 + random.nextInt(2);
			final int up = 1 + random.nextInt(2);
			BlockPos at = origin.above(from);
			for (int i = 0; i < out; i++) {
				at = at.relative(way);
				set(level, at, NestBlocks.LATTICE.defaultBlockState());
			}
			for (int i = 0; i < up; i++) {
				at = at.above();
				set(level, at, NestBlocks.LATTICE.defaultBlockState());
			}
			cluster(level, at.above(), random, 2 + random.nextInt(2));
		}
		// the crown
		cluster(level, origin.above(height), random, 3 + random.nextInt(2));
		return true;
	}

	/** May a shape grow here (air, or something soft like grass or a flower)? */
	private static boolean free(final WorldGenLevel level, final BlockPos pos) {
		final BlockState state = level.getBlockState(pos);
		return state.isAir() || state.canBeReplaced() && !state.liquid() || state.is(BlockTags.LEAVES) && !state.is(NestBlocks.GLIMLEAF);
	}

	private static void set(final WorldGenLevel level, final BlockPos pos, final BlockState state) {
		if (free(level, pos)) {
			level.setBlock(pos, state, 2);
		}
	}

	private static BlockState leaf() {
		return NestBlocks.GLIMLEAF.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
	}

	/** Is this good ground to grow from? */
	private static boolean ground(final BlockState state) {
		return state.is(NestBlocks.BLOOM_MOSS) || state.is(Blocks.GRASS_BLOCK) || state.is(BlockTags.DIRT);
	}

	/**
	 * A cluster of glimleaf cubes round `middle`: a box (2 to 4 across, 2 or 3 high) with its corners nibbled off, and a few
	 * loose cubes beside it.
	 */
	private static void cluster(final WorldGenLevel level, final BlockPos middle, final RandomSource random, final int size) {
		final int sx = size;
		final int sy = 2 + random.nextInt(2);
		final int sz = Math.max(2, size + random.nextInt(3) - 1);
		final int x0 = middle.getX() - sx / 2;
		final int y0 = middle.getY() - sy / 2;
		final int z0 = middle.getZ() - sz / 2;
		for (int x = 0; x < sx; x++) {
			for (int y = 0; y < sy; y++) {
				for (int z = 0; z < sz; z++) {
					final boolean cornerX = x == 0 || x == sx - 1;
					final boolean cornerY = y == 0 || y == sy - 1;
					final boolean cornerZ = z == 0 || z == sz - 1;
					if (cornerX && cornerY && cornerZ && random.nextInt(3) != 0) {
						continue;
					}
					set(level, new BlockPos(x0 + x, y0 + y, z0 + z), leaf());
				}
			}
		}
		for (int i = 0; i < 1 + random.nextInt(3); i++) {
			final BlockPos loose = new BlockPos(x0 - 1 + random.nextInt(sx + 2), y0 + random.nextInt(sy + 1), z0 - 1 + random.nextInt(sz + 2));
			set(level, loose, leaf());
		}
	}
}
