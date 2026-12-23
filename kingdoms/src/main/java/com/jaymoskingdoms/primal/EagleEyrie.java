package com.jaymoskingdoms.primal;

import com.mojang.serialization.MapCodec;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;

/**
 * An eagles' nest on the highest ground or treetop of its chunk, with one to three birds. Rare (Andy, 2026-12-23: "about one
 * nest on a mountain"): one chunk of every {@link #REGION} by {@link #REGION} is tried, and it needs to be
 * {@link EagleNests#OVER_SEA} blocks over the sea there. A third of them have eggs; else there may be a chick.
 */
public record EagleEyrie() implements Feature {
	public static final MapCodec<EagleEyrie> CODEC = MapCodec.unit(new EagleEyrie());
	static final int REGION = 8;
	private static final long SALT = 0x4541474C45L;
	/** The columns of the chunk it looks at for the highest. */
	static final int TRIES = 24;
	static final float EGGS = 1.0F / 3.0F, MATE = 0.5F, CHICK = 0.25F;

	@Override
	public MapCodec<EagleEyrie> codec() {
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
		BlockPos top = null;
		for (int i = 0; i < TRIES; i++) {
			BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, new BlockPos((cx << 4) + 1 + random.nextInt(14), 0, (cz << 4) + 1 + random.nextInt(14)));
			if ((top == null || at.getY() > top.getY()) && fits(level, at)) {
				top = at;
			}
		}
		if (top == null || top.getY() < level.getSeaLevel() + EagleNests.OVER_SEA) {
			return false;
		}
		Holder<Biome> land = level.getBiome(top);
		EagleBreed breed = null;
		for (EagleBreed b : EagleBreed.values()) {
			if (land.is(b.home)) {
				breed = b;
			}
		}
		if (breed == null) {
			return false;
		}
		// (up to four side by side, as far as the ground goes on level)
		BlockState nest = PrimalEagles.NEST.defaultBlockState();
		List<BlockPos> heap = new ArrayList<>();
		for (BlockPos p : List.of(top, top.east(), top.south(), top.east().south())) {
			if (fits(level, p)) {
				level.setBlock(p, nest, Block.UPDATE_CLIENTS);
				heap.add(p);
			}
		}
		boolean eggs = random.nextFloat() < EGGS;
		for (BlockPos p : heap) {
			BlockState state = EagleNests.sides(level, p, nest);
			if (eggs && p == heap.getLast()) {
				state = state.setValue(EagleNest.EGGS, 1 + random.nextInt(2)).setValue(EagleNest.BIRD, breed);
			}
			level.setBlock(p, state, Block.UPDATE_CLIENTS);
		}
		bird(level, breed, heap.getFirst(), top, false, random);
		if (random.nextFloat() < MATE) {
			bird(level, breed, heap.get(heap.size() / 2), top, false, random);
			if (!eggs && random.nextFloat() < CHICK) {
				bird(level, breed, heap.getLast(), top, true, random);
			}
		}
		return true;
	}

	private static boolean fits(WorldGenLevel level, BlockPos at) {
		BlockState there = level.getBlockState(at);
		return (there.isAir() || there.canBeReplaced()) && there.getFluidState().isEmpty()
			&& level.getBlockState(at.below()).isCollisionShapeFullBlock(level, at.below());
	}

	private static void bird(WorldGenLevel level, EagleBreed breed, BlockPos at, BlockPos nest, boolean young, RandomSource random) {
		WildEagle eagle = PrimalEagles.type(breed).create(level.getLevel(), EntitySpawnReason.CHUNK_GENERATION);
		if (eagle == null) {
			return;
		}
		eagle.snapTo(at.getX() + 0.5, at.getY() + EagleNest.DEEP, at.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
		eagle.finalizeSpawn(level, level.getCurrentDifficultyAt(at), EntitySpawnReason.CHUNK_GENERATION, null);
		eagle.setBaby(young);
		eagle.mind.nest(nest);
		level.addFreshEntityWithPassengers(eagle);
	}
}
