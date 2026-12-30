package com.jaymospowers.power.zfighter.incursion;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;

/**
 * The land of a falling world, a chunk at a time ({@code worldgen/biome/falling_world.json}): a broken city round every place
 * one can be come down on ({@link Landing#city}), craters through it and all round it, and heaps of rubble on the bare ground
 * between. The craters follow Incursions: Colliding Worlds' ({@code Ruin}, davit, with their leave).
 */
public record FallingWorldFeature() implements Feature {
	public static final MapCodec<FallingWorldFeature> CODEC = MapCodec.unit(FallingWorldFeature::new);

	/** How far the city reaches from its middle (chunks). */
	public static final int REACH = 6;
	/** Craters: one to a square this wide at most, this likely, this wide across (blocks, half), and none so near the heart. */
	private static final int CELL = 88;
	private static final double LIKELY = 0.6, LEAST = 5.0, MORE = 17.0, HEART_ROOM = 26.0;
	/** What stands over a crater goes too, this high up. */
	private static final int OVER = 72;
	/** The heaps' most height (blocks) and how wide they run. */
	private static final double HEAP = 5.0, HEAP_WIDE = 19.0;

	@Override
	public MapCodec<FallingWorldFeature> codec() {
		return CODEC;
	}

	@Override
	public boolean place(WorldGenLevel level, ChunkGenerator chunkGenerator, RandomSource random, BlockPos origin) {
		int chunkX = origin.getX() >> 4, chunkZ = origin.getZ() >> 4;
		int cityX = Math.round(chunkX / (float) Landing.APART) * Landing.APART;
		int cityZ = chunkZ > Landing.APART / 2 ? Landing.APART : chunkZ < -Landing.APART / 2 ? -Landing.APART : 0;
		int style = cityZ > 0 ? FallingCity.DEAD : cityZ < 0 ? FallingCity.STRIPPED : FallingCity.LIVING;
		long seed = level.getSeed() * 37L + cityX * 341873128712L + cityZ * 132897987541L;
		int dx = chunkX - cityX, dz = chunkZ - cityZ;
		boolean city = dx * dx + dz * dz <= REACH * REACH;
		if (city) {
			new FallingCity(level, cityX, cityZ, seed, style, chunkX, chunkZ, Landing.FLOOR).all();
		}
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		BlockPos heart = Landing.heart(cityX, cityZ);
		for (int x = chunkX * 16; x < chunkX * 16 + 16; x++) {
			for (int z = chunkZ * 16; z < chunkZ * 16 + 16; z++) {
				int deep = Math.hypot(x - heart.getX(), z - heart.getZ()) < HEART_ROOM ? 0 : (int) crater(seed, x, z);
				if (deep >= 1) {
					dig(level, pos, seed, x, z, deep, style);
				} else if (!city) {
					heap(level, pos, seed, x, z, style);
				}
			}
		}
		return true;
	}

	/** The same broken city where that world came down on ours ({@code pangaea/PangaeaLand}): the part of it on this chunk, its streets at {@code floor}. */
	public static void city(WorldGenLevel level, int cityX, int cityZ, long seed, boolean dead, int chunkX, int chunkZ, int floor) {
		int dx = chunkX - cityX, dz = chunkZ - cityZ;
		if (dx * dx + dz * dz <= REACH * REACH) {
			new FallingCity(level, cityX, cityZ, seed, dead ? FallingCity.DEAD : FallingCity.LIVING, chunkX, chunkZ, floor).all();
		}
	}

	/** How deep the craters go at (x, z). */
	private static double crater(long seed, int x, int z) {
		double most = 0.0;
		int cx = Math.floorDiv(x, CELL), cz = Math.floorDiv(z, CELL);
		for (int i = cx - 1; i <= cx + 1; i++) {
			for (int j = cz - 1; j <= cz + 1; j++) {
				if (hash(seed + 6L, i, j) > LIKELY) {
					continue;
				}
				double r = LEAST + MORE * Math.pow(hash(seed + 9L, i, j), 1.5);
				double d = Math.hypot(x + 0.5 - (i + hash(seed + 7L, i, j)) * CELL, z + 0.5 - (j + hash(seed + 8L, i, j)) * CELL) / r;
				if (d < 1.0) {
					most = Math.max(most, r * 0.5 * (1.0 - d * d));
				}
			}
		}
		return most;
	}

	private static void dig(WorldGenLevel level, BlockPos.MutableBlockPos pos, long seed, int x, int z, int deep, int style) {
		for (int y = Landing.FLOOR + OVER; y > Landing.FLOOR - deep; y--) {
			if (!level.getBlockState(pos.set(x, y, z)).isAir()) {
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			}
		}
		double roll = hash(seed + 10L, x, z);
		Block floor = style == FallingCity.STRIPPED
			? (roll < 0.45 ? Blocks.TUFF : roll < 0.78 ? Blocks.ANDESITE : Blocks.GRAVEL)
			: deep > 7 ? (roll < 0.5 ? Blocks.MAGMA_BLOCK : Blocks.BASALT)
			: style == FallingCity.DEAD ? (roll < 0.6 ? Blocks.BLACKSTONE : roll < 0.95 ? Blocks.BASALT : Blocks.MAGMA_BLOCK)
			: (roll < 0.45 ? Blocks.COARSE_DIRT : roll < 0.7 ? Blocks.GRAVEL : roll < 0.97 ? Blocks.TUFF : Blocks.MAGMA_BLOCK);
		level.setBlock(pos.set(x, Landing.FLOOR - deep, z), floor.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
	}

	/** The bare ground: what it's made of, and what has fallen on it. */
	private static void heap(WorldGenLevel level, BlockPos.MutableBlockPos pos, long seed, int x, int z, int style) {
		double wide = smooth(seed + 12L, x / HEAP_WIDE, z / HEAP_WIDE), fine = smooth(seed + 13L, x / 6.0, z / 6.0);
		int high = Mth.floor(Math.max(0.0, wide * 1.6 - 0.7 + (fine - 0.5) * 0.5) * HEAP);
		for (int y = 0; y <= high; y++) {
			double roll = hash(seed + 14L + y, x, z);
			Block block = style == FallingCity.STRIPPED
				? (roll < 0.4 ? Blocks.GRAVEL : roll < 0.7 ? Blocks.ANDESITE : roll < 0.92 ? Blocks.TUFF : Blocks.BASALT)
				: style == FallingCity.DEAD ? (roll < 0.5 ? Blocks.BLACKSTONE : roll < 0.8 ? Blocks.BASALT : roll < 0.97 ? Blocks.TUFF : Blocks.MAGMA_BLOCK)
				: (roll < 0.4 ? Blocks.COARSE_DIRT : roll < 0.65 ? Blocks.GRAVEL : roll < 0.9 ? Blocks.COBBLESTONE : Blocks.CRACKED_STONE_BRICKS);
			BlockState state = block.defaultBlockState();
			level.setBlock(pos.set(x, Landing.FLOOR + y, z), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		}
	}

	private static double hash(long seed, int x, int z) {
		long h = seed ^ x * 341873128712L ^ z * 132897987541L;
		h = (h ^ h >>> 30) * -4658895280553007687L;
		h = (h ^ h >>> 27) * -7723592293110705685L;
		return ((h ^ h >>> 31) >>> 11) * 1.1102230246251565E-16;
	}

	/** {@link #hash} run smoothly from corner to corner. */
	private static double smooth(long seed, double x, double z) {
		int ix = Mth.floor(x), iz = Mth.floor(z);
		double fx = x - ix, fz = z - iz;
		fx = fx * fx * (3.0 - 2.0 * fx);
		fz = fz * fz * (3.0 - 2.0 * fz);
		return Mth.lerp(fz, Mth.lerp(fx, hash(seed, ix, iz), hash(seed, ix + 1, iz)), Mth.lerp(fx, hash(seed, ix, iz + 1), hash(seed, ix + 1, iz + 1)));
	}
}
