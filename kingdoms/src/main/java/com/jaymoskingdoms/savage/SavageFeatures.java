package com.jaymoskingdoms.savage;

import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;

/** What the Savage biomes put on the ground that vanilla's features don't: the termite cluster. */
public final class SavageFeatures {
	/** A cluster's middle tower is this tall (at least, plus up to this many more); the mounds round it are one or two high. */
	static final int TOWER_MIN = 2, TOWER_EXTRA = 2;
	/** Each of the eight spots round the tower gets a mound this often (1 in n is left bare). */
	static final int BARE_ONE_IN = 3;

	private SavageFeatures() {
	}

	static void register() {
		Registry.register(BuiltInRegistries.FEATURE_TYPE, JaymosKingdoms.id("termite_cluster"), TermiteCluster.CODEC);
	}

	/**
	 * Where: the mound veld (often) and the thornwild (rarely). A tower of mound blocks on firm earth with a few lower ones
	 * round its foot, each stocked a little at random. The termites need dry plant near to keep them stocked.
	 */
	public record TermiteCluster() implements Feature {
		public static final MapCodec<TermiteCluster> CODEC = MapCodec.unit(TermiteCluster::new);

		@Override
		public MapCodec<TermiteCluster> codec() {
			return CODEC;
		}

		@Override
		public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
			int cx = origin.getX(), cz = origin.getZ();
			if (!column(level, random, cx, cz, TOWER_MIN + random.nextInt(TOWER_EXTRA + 1))) {
				return false;
			}
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					if ((dx != 0 || dz != 0) && random.nextInt(BARE_ONE_IN) != 0) {
						column(level, random, cx + dx, cz + dz, 1 + random.nextInt(2));
					}
				}
			}
			return true;
		}

		private static boolean column(WorldGenLevel level, RandomSource random, int x, int z, int height) {
			int ground = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1;
			BlockPos floor = new BlockPos(x, ground, z);
			if (!level.getFluidState(floor.above()).isEmpty() || !level.getBlockState(floor).is(BlockTags.DIRT) && !level.getBlockState(floor).is(BlockTags.SAND)) {
				return false;
			}
			for (int i = 1; i <= height; i++) {
				level.setBlock(floor.above(i), Savage.TERMITE_MOUND.defaultBlockState()
					.setValue(TermiteMound.STOCK, Savage.STOCK_RICH + random.nextInt(Savage.STOCK_MAX - Savage.STOCK_RICH + 1)), Block.UPDATE_CLIENTS);
			}
			return true;
		}
	}
}
