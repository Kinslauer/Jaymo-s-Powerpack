package com.jaymoskingdoms.primal;

import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.serialization.MapCodec;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;

/**
 * An eagles' nest on the highest ground or treetop of its chunk, with one to three birds. Rare (Andy, 2026-12-23: "about one
 * nest on a mountain"): one chunk of every {@link #REGION} by {@link #REGION} is tried, and it needs to be
 * {@link EagleNests#OVER_SEA} blocks over the sea there; bald eagles nest lower by water ({@link #LAKES}). A third of them have eggs; else there may be a chick.
 */
public record EagleEyrie() implements Feature {
	public static final MapCodec<EagleEyrie> CODEC = MapCodec.unit(new EagleEyrie());
	static final int REGION = 8;
	/** Where the bald eagle nests by the water: there a nest needs open water about it, and only to be this far over the sea (blocks). */
	private static final TagKey<Biome> LAKES = TagKey.create(Registries.BIOME, JaymosKingdoms.id("bald_eagle_lakes"));
	static final int OVER_LAKE = 8;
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
			if (level.getBlockState(at.below()).is(Blocks.SNOW)) {
				at = at.below();
			}
			if ((top == null || at.getY() > top.getY()) && fits(level, at)) {
				top = at;
			}
		}
		if (top == null) {
			return false;
		}
		Holder<Biome> land = level.getBiome(top);
		boolean lake = land.is(LAKES);
		if (top.getY() < level.getSeaLevel() + (lake ? OVER_LAKE : EagleNests.OVER_SEA) || lake && !water(level, cx, cz)) {
			return false;
		}
		List<EagleBreed> live = Arrays.stream(EagleBreed.values()).filter(b -> land.is(b.home) && b.type() != null).toList();
		if (live.isEmpty()) {
			return false;
		}
		EagleBreed breed = live.get(random.nextInt(live.size()));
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

	/** Whether there's open water in the chunk or those round it. */
	private static boolean water(WorldGenLevel level, int cx, int cz) {
		for (int x = -14; x < 32; x += 4) {
			for (int z = -14; z < 32; z += 4) {
				BlockPos on = level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE_WG, new BlockPos((cx << 4) + x, 0, (cz << 4) + z)).below();
				if (level.getFluidState(on).is(FluidTags.WATER) || level.getBlockState(on).is(Blocks.ICE)) {
					return true;
				}
			}
		}
		return false;
	}

	private static boolean fits(WorldGenLevel level, BlockPos at) {
		BlockState there = level.getBlockState(at);
		return (there.isAir() || there.canBeReplaced()) && there.getFluidState().isEmpty()
			&& level.getBlockState(at.below()).isCollisionShapeFullBlock(level, at.below());
	}

	private static void bird(WorldGenLevel level, EagleBreed breed, BlockPos at, BlockPos nest, boolean young, RandomSource random) {
		if (!(breed.type().create(level.getLevel(), EntitySpawnReason.CHUNK_GENERATION) instanceof Mob eagle)) {
			return;
		}
		eagle.snapTo(at.getX() + 0.5, at.getY() + EagleNest.DEEP, at.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
		eagle.finalizeSpawn(level, level.getCurrentDifficultyAt(at), EntitySpawnReason.CHUNK_GENERATION, null);
		eagle.setBaby(young);
		EagleNests.own(eagle, nest);
		level.addFreshEntityWithPassengers(eagle);
	}
}
