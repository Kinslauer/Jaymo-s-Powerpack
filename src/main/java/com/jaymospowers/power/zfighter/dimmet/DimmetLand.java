package com.jaymospowers.power.zfighter.dimmet;

import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Dimmet's land: low hills of leaf mould and thread, black ponds, and the trunks of a wood that died with its sun, with great mushrooms
 * standing among them. It's flat round the middle, where its one village is ({@link DimmetVillage}).
 */
public final class DimmetLand {
	// ---- tuning ----
	static final int BOTTOM = -64, HEIGHT = 384;
	/** The ponds' water stands this high; the hills' feet and how much they rise from there. */
	static final int WATER = 62;
	private static final double FEET = 55.0, RISE = 38.0, BROAD = 150.0;
	/** The village stands on flat ground this high, this far round the middle, and the hills are back this much farther out. */
	static final int GREEN_Y = 70;
	private static final double GREEN = 33.0, EDGE = 34.0;
	/** Nothing grows this near the middle. */
	private static final double CLEARED = 40.0;
	/** You come down this far from the middle, somewhere (blocks): near enough to find it, far enough not to be heard. */
	private static final double LANDS_FROM = 90.0, LANDS_TO = 130.0;
	/** Glades, where nothing grows, are where the slow noise is over this. */
	private static final double GLADE = 0.6;
	private static final int TRIES = 48;

	private static volatile DimmetLand last;

	private final long seed;

	private DimmetLand(long seed) {
		this.seed = seed;
	}

	/** Its land for the world seed {@code seed}. */
	public static DimmetLand of(long seed) {
		DimmetLand land = last;
		if (land == null || land.seed != seed) {
			last = land = new DimmetLand(seed);
		}
		return land;
	}

	/** Its land for whatever seed was last asked for. */
	static DimmetLand any() {
		DimmetLand land = last;
		return land == null ? of(0L) : land;
	}

	// ---------------------------------------------------------------- its shape

	private double at(int salt, int x, int z) {
		long h = this.seed + salt * 0x632BE59BD9B4E019L + x * 0x9E3779B97F4A7C15L + z * 0xC2B2AE3D27D4EB4FL;
		h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
		h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
		return ((h ^ h >>> 31) >>> 11) * 0x1.0p-53;
	}

	private static double smooth(double t) {
		return t * t * (3.0 - 2.0 * t);
	}

	private double soft(int salt, double x, double z) {
		int x0 = (int) Math.floor(x), z0 = (int) Math.floor(z);
		double u = smooth(x - x0), v = smooth(z - z0);
		double a = this.at(salt, x0, z0), b = this.at(salt, x0 + 1, z0), c = this.at(salt, x0, z0 + 1), d = this.at(salt, x0 + 1, z0 + 1);
		return a + (b - a) * u + (c - a + (a - b - c + d) * u) * v;
	}

	/** The top block of the ground there. */
	public int ground(int x, int z) {
		double far = Math.hypot(x, z);
		if (far <= GREEN) {
			return GREEN_Y;
		}
		double high = this.soft(1, x / BROAD, z / BROAD) * 0.62 + this.soft(2, x / 61.0, z / 61.0) * 0.27 + this.soft(3, x / 23.0, z / 23.0) * 0.11;
		double hills = FEET + RISE * high;
		return (int) Math.round(far >= GREEN + EDGE ? hills : GREEN_Y + (hills - GREEN_Y) * smooth((far - GREEN) / EDGE));
	}

	private boolean glade(int x, int z) {
		return this.soft(5, x / 26.0, z / 26.0) > GLADE;
	}

	private BlockState top(int x, int z, int ground) {
		if (ground <= WATER) {
			return Blocks.GRAVEL.defaultBlockState();
		}
		double kind = this.soft(6, x / 9.0, z / 9.0);
		return (kind > 0.68 ? Blocks.MYCELIUM : kind < 0.26 ? Blocks.COARSE_DIRT : Blocks.PODZOL).defaultBlockState();
	}

	/** Somewhere to come down: dry level ground in a glade, some way out from the village. */
	public static BlockPos landing(ServerLevel level) {
		RandomSource random = level.getRandom();
		DimmetLand land = of(level.getSeed());
		BlockPos dry = null;
		for (int i = 0; i < TRIES; i++) {
			double turn = random.nextDouble() * Math.PI * 2.0, far = LANDS_FROM + random.nextDouble() * (LANDS_TO - LANDS_FROM);
			int x = (int) (Math.cos(turn) * far), z = (int) (Math.sin(turn) * far), ground = land.ground(x, z);
			if (ground <= WATER) {
				continue;
			}
			dry = new BlockPos(x, ground + 1, z);
			boolean flat = true;
			for (int side = 0; side < 4 && flat; side++) {
				int ox = x + (side == 0 ? 3 : side == 1 ? -3 : 0), oz = z + (side == 2 ? 3 : side == 3 ? -3 : 0);
				flat = Math.abs(land.ground(ox, oz) - ground) <= 1 && land.glade(ox, oz);
			}
			if (flat) {
				break;
			}
		}
		return dry != null ? dry : new BlockPos((int) GREEN, GREEN_Y + 1, 0);
	}

	// ---------------------------------------------------------------- making a chunk

	/** Makes the whole of {@code chunk}, and says what biome it has. */
	void fill(ChunkAccess chunk, BiomeResolver biomes) {
		int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ(), low = chunk.getMinY(), high = chunk.getMaxY();
		BlockState bedrock = Blocks.BEDROCK.defaultBlockState(), deep = Blocks.DEEPSLATE.defaultBlockState(), stone = Blocks.STONE.defaultBlockState(), dirt = Blocks.DIRT.defaultBlockState(),
			water = Blocks.WATER.defaultBlockState();
		LevelChunkSection[] sections = chunk.getSections();
		for (LevelChunkSection section : sections) {
			section.acquire();
		}
		try {
			for (int i = 0; i < 256; i++) {
				int x = i & 15, z = i >> 4, ground = this.ground(x0 + x, z0 + z), rim = (int) (this.at(7, x0 + x, z0 + z) * 5.0);
				BlockState top = this.top(x0 + x, z0 + z, ground);
				for (int y = Math.max(low, BOTTOM); y <= Math.min(high, Math.max(ground, WATER)); y++) {
					BlockState state = y == BOTTOM ? bedrock : y > ground ? water : y == ground ? top : y > ground - 4 ? dirt : y < rim ? deep : stone;
					sections[y - low >> 4].setBlockState(x, y - low & 15, z, state, false);
				}
			}
			for (int s = 0; s < sections.length; s++) {
				sections[s].fillBiomesFromNoise(biomes, x0 >> 2, chunk.getMinSectionY() + s << 2, z0 >> 2);
			}
		} finally {
			for (LevelChunkSection section : sections) {
				section.recalcBlockCounts();
				section.release();
			}
		}
		Heightmap.primeHeightmaps(chunk, EnumSet.of(Heightmap.Types.OCEAN_FLOOR_WG, Heightmap.Types.WORLD_SURFACE_WG));
	}

	/** What stands on {@code chunk}: the dead wood, the mushrooms, and its share of the village. */
	void dress(WorldGenLevel level, ChunkAccess chunk) {
		int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
		RandomSource random = RandomSource.create(this.seed ^ chunk.getPos().pack() * 0x5DEECE66DL);
		for (int i = 0; i < 12; i++) {
			int x = x0 + random.nextInt(16), z = z0 + random.nextInt(16), ground = this.ground(x, z);
			if (ground <= WATER || Math.hypot(x, z) < CLEARED) {
				continue;
			}
			BlockPos foot = new BlockPos(x, ground + 1, z);
			if (!level.isEmptyBlock(foot)) {
				continue;
			}
			if (i >= 5) {
				level.setBlock(foot, (random.nextInt(4) == 0 ? Blocks.RED_MUSHROOM : Blocks.BROWN_MUSHROOM).defaultBlockState(), Block.UPDATE_CLIENTS);
			} else if (!this.glade(x, z)) {
				if (random.nextInt(5) == 0) {
					mushroom(level, foot, random);
				} else {
					trunk(level, foot, random);
				}
			}
		}
		DimmetVillage.lay(level, chunk.getPos());
	}

	/** A tree with no leaves left on it. */
	private static void trunk(WorldGenLevel level, BlockPos foot, RandomSource random) {
		BlockState log = (random.nextBoolean() ? Blocks.PALE_OAK_LOG : Blocks.STRIPPED_PALE_OAK_LOG).defaultBlockState();
		int tall = 4 + random.nextInt(7);
		for (int y = 0; y < tall; y++) {
			level.setBlock(foot.above(y), log, Block.UPDATE_CLIENTS);
		}
		for (int arm = 0; arm < tall / 3; arm++) {
			Direction way = Direction.Plane.HORIZONTAL.getRandomDirection(random);
			BlockPos from = foot.above(2 + random.nextInt(tall - 2));
			int reach = 1 + random.nextInt(3);
			for (int i = 1; i <= reach; i++) {
				BlockPos at = from.relative(way, i);
				if (!level.isEmptyBlock(at)) {
					break;
				}
				level.setBlock(at, log.setValue(RotatedPillarBlock.AXIS, way.getAxis()), Block.UPDATE_CLIENTS);
			}
		}
	}

	private static void mushroom(WorldGenLevel level, BlockPos foot, RandomSource random) {
		int tall = 4 + random.nextInt(3);
		for (int dx = -2; dx <= 2; dx++) {
			for (int dz = -2; dz <= 2; dz++) {
				BlockPos cap = foot.offset(dx, tall, dz);
				if (Math.abs(dx) + Math.abs(dz) < 4 && level.isEmptyBlock(cap)) {
					level.setBlock(cap, Blocks.BROWN_MUSHROOM_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
				}
			}
		}
		for (int y = 0; y < tall; y++) {
			level.setBlock(foot.above(y), Blocks.MUSHROOM_STEM.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
	}
}
