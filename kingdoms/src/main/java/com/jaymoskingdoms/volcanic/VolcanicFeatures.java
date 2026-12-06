package com.jaymoskingdoms.volcanic;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.lands.LandBlocks;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;

/** What the Volcanic biomes put on the ground that the ashlands' features ({@code lands.LandFeatures}) don't: the cinder cone. */
public final class VolcanicFeatures {
	/** A cone's radius and height: at least, and up to this many more. The radius stays inside the 15 blocks a feature may write from its origin. */
	static final int RADIUS_MIN = 8, RADIUS_EXTRA = 5, HEIGHT_MIN = 6, HEIGHT_EXTRA = 4;
	/** How steep the slope is: the profile is (1 - distance / radius) to this power, so it is steep at the top and long at the foot. */
	static final double PROFILE = 1.3;
	/** The crater's radius (at least, plus up to this many more), its depth below the peak, and the lava pool's radius in it. */
	static final int CRATER_MIN = 2, CRATER_EXTRA = 1, CRATER_DEPTH = 4, LAVA_RADIUS = 1;
	/** The ground a cone may rise from may differ this much in height over its foot, and any fluid on it forbids it. */
	static final int FOOT_SPREAD = 6;
	/** Of the slope's blocks, this many in 100 are tuff (the foot's ash-cemented rock), the rest basalt; the upper third is blackstone. */
	static final int TUFF_PERCENT = 40;

	private VolcanicFeatures() {
	}

	static void register() {
		Registry.register(BuiltInRegistries.FEATURE_TYPE, JaymosKingdoms.id("cinder_cone"), CinderCone.CODEC);
	}

	private static int ground(WorldGenLevel level, int x, int z) {
		return level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1;
	}

	private static void set(WorldGenLevel level, int x, int y, int z, BlockState state) {
		BlockPos pos = new BlockPos(x, y, z);
		if (!level.getBlockState(pos).is(Blocks.BEDROCK)) {
			level.setBlock(pos, state, Block.UPDATE_CLIENTS);
		}
	}

	/**
	 * Where: the cinder fields and smoking crags, rarely. A cone of basalt, tuff and blackstone over the ground, with a crater in
	 * its top holding a little pool of lava on a magma floor ringed with smoldering basalt, as the vents have. The lava lies below
	 * the floor ring's own level only at the middle, with solid floor round it, so it stays where it is.
	 */
	public record CinderCone() implements Feature {
		public static final MapCodec<CinderCone> CODEC = MapCodec.unit(CinderCone::new);

		@Override
		public MapCodec<CinderCone> codec() {
			return CODEC;
		}

		@Override
		public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
			int radius = RADIUS_MIN + random.nextInt(RADIUS_EXTRA + 1), height = HEIGHT_MIN + random.nextInt(HEIGHT_EXTRA + 1);
			int cx = origin.getX(), cz = origin.getZ(), base = ground(level, cx, cz);
			int low = base, high = base;
			for (int dx = -radius; dx <= radius; dx += 2) {
				for (int dz = -radius; dz <= radius; dz += 2) {
					if (dx * dx + dz * dz > radius * radius) {
						continue;
					}
					int g = ground(level, cx + dx, cz + dz);
					BlockPos surface = new BlockPos(cx + dx, g, cz + dz);
					if (!level.getFluidState(surface).isEmpty() || !level.getFluidState(surface.above()).isEmpty()) {
						return false;
					}
					low = Math.min(low, g);
					high = Math.max(high, g);
				}
			}
			if (high - low > FOOT_SPREAD) {
				return false;
			}
			int craterRadius = CRATER_MIN + random.nextInt(CRATER_EXTRA + 1), peak = base + height, floor = peak - CRATER_DEPTH;
			for (int dx = -radius; dx <= radius; dx++) {
				for (int dz = -radius; dz <= radius; dz++) {
					double d = Math.hypot(dx, dz);
					if (d > radius) {
						continue;
					}
					int x = cx + dx, z = cz + dz, g = ground(level, x, z);
					int top = base + (int)Math.round(height * Math.pow(1.0 - d / radius, PROFILE));
					for (int y = g + 1; y <= top; y++) {
						set(level, x, y, z, slope(random, y - base, height));
					}
					int clear = Math.max(g, top);
					if (d <= craterRadius) {
						for (int y = floor + 1; y <= peak + 1; y++) {
							set(level, x, y, z, Blocks.AIR.defaultBlockState());
						}
						if (d <= LAVA_RADIUS) {
							set(level, x, floor - 1, z, Blocks.MAGMA_BLOCK.defaultBlockState());
							set(level, x, floor, z, Blocks.LAVA.defaultBlockState());
						} else {
							set(level, x, floor, z, (random.nextInt(3) == 0 ? Blocks.MAGMA_BLOCK : LandBlocks.SMOLDERING_BASALT).defaultBlockState());
						}
					} else if (clear + 1 > g && level.getBlockState(new BlockPos(x, clear + 1, z)).canBeReplaced()) {
						set(level, x, clear + 1, z, Blocks.AIR.defaultBlockState());
					}
				}
			}
			return true;
		}

		private static BlockState slope(RandomSource random, int above, int height) {
			if (above * 3 >= height * 2) {
				return (random.nextInt(4) == 0 ? Blocks.BASALT : Blocks.BLACKSTONE).defaultBlockState();
			}
			return (random.nextInt(100) < TUFF_PERCENT ? Blocks.TUFF : Blocks.BASALT).defaultBlockState();
		}
	}
}
