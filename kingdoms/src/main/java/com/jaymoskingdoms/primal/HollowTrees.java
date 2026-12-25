package com.jaymoskingdoms.primal;

import com.mojang.serialization.MapCodec;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;

/** One tree in a chunk in {@link #ODDS} is hollow near the foot, as often as not with a snake or two of that country in it. */
public record HollowTrees() implements Feature {
	public static final MapCodec<HollowTrees> CODEC = MapCodec.unit(new HollowTrees());
	static final int ODDS = 12, TRIES = 32, LEAST = 4;
	static final float LIVED_IN = 0.6F, TWO = 0.3F;

	@Override
	public MapCodec<HollowTrees> codec() {
		return CODEC;
	}

	@Override
	public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
		if (random.nextInt(ODDS) != 0) {
			return false;
		}
		int x = origin.getX() >> 4 << 4, z = origin.getZ() >> 4 << 4;
		for (int i = 0; i < TRIES; i++) {
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x + random.nextInt(16), 0, z + random.nextInt(16))).below();
			if (level.getBiome(top).is(PrimalSnake.WOODS) && hollow(level, top, random)) {
				return true;
			}
		}
		return false;
	}

	private static boolean trunk(BlockState state, Block log) {
		return state.is(log) && state.getValue(RotatedPillarBlock.AXIS) == Direction.Axis.Y;
	}

	/** Hollows the trunk whose top is {@code top}, if it is one. */
	static boolean hollow(WorldGenLevel level, BlockPos top, RandomSource random) {
		Block log = level.getBlockState(top).getBlock();
		HollowLog hollow = PrimalSnake.HOLLOWS.get(log);
		if (hollow == null) {
			return false;
		}
		BlockPos foot = top;
		while (trunk(level.getBlockState(foot), log) && top.getY() - foot.getY() < 40) {
			foot = foot.below();
		}
		if (!level.getBlockState(foot).is(BlockTags.DIRT) && !level.getBlockState(foot).is(BlockTags.GRASS_BLOCKS) || top.getY() - foot.getY() < LEAST) {
			return false;
		}
		BlockPos at = foot.above(1 + random.nextInt(2));
		List<Direction> open = Direction.Plane.HORIZONTAL.stream().filter(d -> {
			BlockState beside = level.getBlockState(at.relative(d));
			return beside.getCollisionShape(level, at.relative(d)).isEmpty() && beside.getFluidState().isEmpty();
		}).toList();
		if (open.isEmpty()) {
			return false;
		}
		level.setBlock(at, hollow.defaultBlockState().setValue(HollowLog.FACING, open.get(random.nextInt(open.size()))), Block.UPDATE_CLIENTS);
		if (random.nextFloat() < LIVED_IN && level.getBlockEntity(at) instanceof HollowLogEntity inside) {
			for (int n = random.nextFloat() < TWO ? 2 : 1; n > 0; n--) {
				LogSnake snake = PrimalSnake.SNAKE.create(level.getLevel(), EntitySpawnReason.CHUNK_GENERATION);
				if (snake != null) {
					snake.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0.0F, 0.0F);
					snake.born(level.getBiome(at), random);
					inside.put(snake, 0);
				}
			}
		}
		return true;
	}
}
