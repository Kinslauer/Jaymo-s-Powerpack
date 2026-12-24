package com.jaymoskingdoms.primal;

import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.serialization.MapCodec;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BrushableBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.storage.loot.LootTable;

/**
 * A cassowary's nest on the jungle floor, a cross of sticks with an egg in the middle, its bird and now and then a chick or two
 * beside it. Most of the earth under it is suspicious gravel that may hide a petrified fruit (Primal's). One chunk of every
 * {@link #REGION} by {@link #REGION} is tried, and only where the ground is level enough.
 */
public record CassowaryGrounds() implements Feature {
	public static final MapCodec<CassowaryGrounds> CODEC = MapCodec.unit(new CassowaryGrounds());
	static final int REGION = 6;
	private static final long SALT = 0x434153534FL;
	static final int TRIES = 24;
	static final float GRAVEL = 0.75F, CHICK = 1.0F / 3.0F;
	private static final ResourceKey<LootTable> BURIED = ResourceKey.create(Registries.LOOT_TABLE, JaymosKingdoms.id("archaeology/cassowary_nest"));

	@Override
	public MapCodec<CassowaryGrounds> codec() {
		return CODEC;
	}

	@Override
	public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
		int cx = origin.getX() >> 4, cz = origin.getZ() >> 4;
		int rx = Math.floorDiv(cx, REGION), rz = Math.floorDiv(cz, REGION);
		RandomSource pick = RandomSource.create(level.getSeed() ^ Mth.getSeed(rx, 0, rz) ^ SALT);
		if (cx != rx * REGION + pick.nextInt(REGION) || cz != rz * REGION + pick.nextInt(REGION)) {
			return false;
		}
		for (int i = 0; i < TRIES; i++) {
			BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
				new BlockPos((cx << 4) + 2 + random.nextInt(12), 0, (cz << 4) + 2 + random.nextInt(12)));
			if (level.getBiome(at).is(PrimalCassowary.HOME) && nest(level, at, random)) {
				return true;
			}
		}
		return false;
	}

	/** Sets the nest out round {@code at}, if there's room: the middle and at least three sides. */
	static boolean nest(WorldGenLevel level, BlockPos at, RandomSource random) {
		List<BlockPos> heap = new ArrayList<>();
		heap.add(at);
		for (Direction d : Direction.Plane.HORIZONTAL) {
			if (fits(level, at.relative(d))) {
				heap.add(at.relative(d));
			}
		}
		if (!fits(level, at) || heap.size() < 4) {
			return false;
		}
		BlockState nest = PrimalCassowary.NEST.defaultBlockState();
		for (BlockPos p : heap) {
			BlockPos under = p.below();
			// (gravel falls: never over a hollow)
			if (random.nextFloat() < GRAVEL && level.getBlockState(under).is(BlockTags.DIRT) && !level.getBlockState(under.below()).canBeReplaced()) {
				level.setBlock(under, Blocks.SUSPICIOUS_GRAVEL.defaultBlockState(), Block.UPDATE_CLIENTS);
				if (level.getBlockEntity(under) instanceof BrushableBlockEntity buried) {
					buried.setLootTable(BURIED, random.nextLong());
				}
			}
			level.setBlock(p, nest, Block.UPDATE_CLIENTS);
		}
		for (BlockPos p : heap) {
			level.setBlock(p, HeapedNest.sides(level, p, nest).setValue(CassowaryNest.EGG, p.equals(at)), Block.UPDATE_CLIENTS);
		}
		bird(level, heap.get(1), at, false, random);
		for (int i = 2; i <= 3; i++) {
			if (random.nextFloat() < CHICK) {
				bird(level, heap.get(i), at, true, random);
			}
		}
		return true;
	}

	private static boolean fits(WorldGenLevel level, BlockPos at) {
		BlockState there = level.getBlockState(at), under = level.getBlockState(at.below());
		return (there.isAir() || there.canBeReplaced()) && there.getFluidState().isEmpty() && level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty()
			&& (under.is(BlockTags.DIRT) || under.is(BlockTags.GRASS_BLOCKS) || under.is(Blocks.MUD)) && under.isCollisionShapeFullBlock(level, at.below());
	}

	private static void bird(WorldGenLevel level, BlockPos at, BlockPos nest, boolean young, RandomSource random) {
		Cassowary bird = PrimalCassowary.CASSOWARY.create(level.getLevel(), EntitySpawnReason.CHUNK_GENERATION);
		if (bird == null) {
			return;
		}
		bird.snapTo(at.getX() + 0.5, at.getY() + HeapedNest.DEEP, at.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
		bird.finalizeSpawn(level, level.getCurrentDifficultyAt(at), EntitySpawnReason.CHUNK_GENERATION, null);
		bird.setBaby(young);
		bird.nest(nest);
		level.addFreshEntityWithPassengers(bird);
	}
}
