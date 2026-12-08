package com.jaymoskingdoms.savage;

import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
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
		Registry.register(BuiltInRegistries.FEATURE_TYPE, JaymosKingdoms.id("hyena_den"), DenFeature.CODEC);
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

	/**
	 * Where: the mound veld, now and then. An old burrow: a flat-topped dome of coarse earth about 3 blocks out from its
	 * middle, a chamber inside with a bone block for its floor's heart ({@link HyenaDen}), and a doorway on one side. Two
	 * hyenas and a pup start in it, so the den is lived in from the first.
	 */
	public record DenFeature() implements Feature {
		public static final MapCodec<DenFeature> CODEC = MapCodec.unit(DenFeature::new);
		/** The ground under the dome may differ by this much from the middle. */
		static final int LEVEL_WITHIN = 2;

		@Override
		public MapCodec<DenFeature> codec() {
			return CODEC;
		}

		@Override
		public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
			int cx = origin.getX(), cz = origin.getZ();
			int ground = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, cx, cz) - 1;
			for (int dx = -3; dx <= 3; dx += 3) {
				for (int dz = -3; dz <= 3; dz += 3) {
					int h = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, cx + dx, cz + dz) - 1;
					BlockPos floor = new BlockPos(cx + dx, h, cz + dz);
					if (Math.abs(h - ground) > LEVEL_WITHIN || !level.getFluidState(floor.above()).isEmpty()
						|| !level.getBlockState(floor).is(BlockTags.DIRT) && !level.getBlockState(floor).is(BlockTags.SAND)) {
						return false;
					}
				}
			}
			for (int dx = -3; dx <= 3; dx++) {
				for (int dz = -3; dz <= 3; dz++) {
					int d2 = dx * dx + dz * dz;
					int height = d2 <= 4 ? 3 : d2 <= 9 ? 2 : d2 <= 13 ? 1 : 0;
					for (int y = 1; y <= height; y++) {
						level.setBlock(new BlockPos(cx + dx, ground + y, cz + dz), Blocks.COARSE_DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
					}
				}
			}
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					for (int y = 1; y <= 2; y++) {
						level.setBlock(new BlockPos(cx + dx, ground + y, cz + dz), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
					}
				}
			}
			level.setBlock(new BlockPos(cx, ground, cz), Blocks.BONE_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
			int sign = random.nextBoolean() ? 1 : -1;
			boolean alongX = random.nextBoolean();
			for (int d = 2; d <= 3; d++) {
				for (int y = 1; y <= 2; y++) {
					level.setBlock(new BlockPos(cx + (alongX ? sign * d : 0), ground + y, cz + (alongX ? 0 : sign * d)), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
				}
			}
			house(level, cx - 1, ground + 1, cz - 1, false);
			house(level, cx + 1, ground + 1, cz + 1, false);
			house(level, cx, ground + 1, cz + 1, true);
			return true;
		}

		private static void house(WorldGenLevel level, int x, int y, int z, boolean pup) {
			Hyena hyena = Savage.HYENA.create(level.getLevel(), EntitySpawnReason.STRUCTURE);
			if (hyena != null) {
				hyena.snapTo(x + 0.5, y, z + 0.5, 0.0F, 0.0F);
				hyena.finalizeSpawn(level, level.getCurrentDifficultyAt(new BlockPos(x, y, z)), EntitySpawnReason.STRUCTURE, null);
				if (pup) {
					hyena.setAge(AgeableMob.BABY_START_AGE);
				}
				level.addFreshEntityWithPassengers(hyena);
			}
		}
	}
}
