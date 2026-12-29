package com.jaymospowers.past;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.Mth;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.StructureSet;

/**
 * The land of the {@link Guttering}: what's left of worlds that fell. Broken plates of ground hang side by side with cracks between them you can
 * jump, each off another world, with a stump of whatever stood there. It's the same everywhere and every time; each visit has a piece of its own
 * ({@link Guttering#PIECE}).
 */
public final class GutterLand extends ChunkGenerator {
	public static final MapCodec<GutterLand> CODEC = RecordCodecBuilder.mapCodec(in -> in.group(
		Biome.CODEC.fieldOf("biome").forGetter(g -> g.biome)).apply(in, in.stable(GutterLand::new)));

	// ---- tuning ----
	/** How far apart the plates' middles are, how many are missing, how wide the cracks are (blocks), and the height they hang round. */
	private static final int CELL = 30, MIDDLE = 70;
	private static final double MISSING = 0.12, CRACK_LEAST = 1.6, CRACK_MORE = 1.6;
	/** How thick a plate is at its edge, and how much more toward its middle. */
	private static final int EDGE = 3, THICK = 15;
	static final int NONE = Integer.MIN_VALUE;

	/** What a plate is made of: its top, what's under that, the rest, and what's left standing on it. */
	private record Off(BlockState top, BlockState under, BlockState rest, BlockState walls, BlockState posts) {
		static Off of(Block top, Block under, Block rest, Block walls, Block posts) {
			return new Off(top.defaultBlockState(), under.defaultBlockState(), rest.defaultBlockState(), walls.defaultBlockState(), posts.defaultBlockState());
		}
	}

	private static final Off[] WORLDS = {
		Off.of(Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.STONE, Blocks.COBBLESTONE, Blocks.OAK_LOG),
		Off.of(Blocks.PODZOL, Blocks.DIRT, Blocks.DEEPSLATE, Blocks.MOSSY_COBBLESTONE, Blocks.DARK_OAK_LOG),
		Off.of(Blocks.SOUL_SOIL, Blocks.BASALT, Blocks.BLACKSTONE, Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.BASALT),
		Off.of(Blocks.SNOW_BLOCK, Blocks.PACKED_ICE, Blocks.BLUE_ICE, Blocks.PACKED_ICE, Blocks.SPRUCE_LOG),
		Off.of(Blocks.CRIMSON_NYLIUM, Blocks.NETHERRACK, Blocks.NETHERRACK, Blocks.NETHER_BRICKS, Blocks.CRIMSON_STEM),
		Off.of(Blocks.END_STONE, Blocks.END_STONE, Blocks.END_STONE, Blocks.END_STONE_BRICKS, Blocks.PURPUR_PILLAR),
		Off.of(Blocks.SMOOTH_SANDSTONE, Blocks.SANDSTONE, Blocks.TERRACOTTA, Blocks.CUT_SANDSTONE, Blocks.CHISELED_SANDSTONE),
		Off.of(Blocks.CONCRETE.pick(DyeColor.GRAY), Blocks.CONCRETE.pick(DyeColor.LIGHT_GRAY), Blocks.ANDESITE, Blocks.CONCRETE.pick(DyeColor.LIGHT_GRAY), Blocks.IRON_BLOCK),
		Off.of(Blocks.MOSS_BLOCK, Blocks.ROOTED_DIRT, Blocks.TUFF, Blocks.MOSSY_STONE_BRICKS, Blocks.JUNGLE_LOG),
		Off.of(Blocks.CALCITE, Blocks.CALCITE, Blocks.SMOOTH_BASALT, Blocks.TUFF_BRICKS, Blocks.AMETHYST_BLOCK)};

	private final Holder<Biome> biome;

	private GutterLand(Holder<Biome> biome) {
		super(new FixedBiomeSource(biome));
		this.biome = biome;
	}

	@Override
	protected MapCodec<? extends ChunkGenerator> codec() {
		return CODEC;
	}

	// ---------------------------------------------------------------- its shape

	/** A number from 0 to 1 for {@code (a, b)}, the same each time. */
	private static double at(int salt, int a, int b) {
		long h = salt * 0x9E3779B97F4A7C15L + a * 0xC2B2AE3D27D4EB4FL + b * 0x165667B19E3779F9L;
		h = (h ^ h >>> 31) * 0xBF58476D1CE4E5B9L;
		h = (h ^ h >>> 29) * 0x94D049BB133111EBL;
		return ((h ^ h >>> 32) & 0xFFFFFFL) / (double) 0x1000000L;
	}

	/** The plate that has the column at {@code (x, z)}: its cell, how far in from its edge that is, and where it is from its middle. */
	private record Spot(int cx, int cz, double in, int dx, int dz) {
	}

	private static double middleX(int cx, int cz) {
		return (cx + 0.2 + 0.6 * at(1, cx, cz)) * CELL;
	}

	private static double middleZ(int cx, int cz) {
		return (cz + 0.2 + 0.6 * at(2, cx, cz)) * CELL;
	}

	private static boolean missing(int cx, int cz) {
		return at(3, cx, cz) < MISSING;
	}

	private static Spot spot(int x, int z) {
		int ox = Math.floorDiv(x, CELL), oz = Math.floorDiv(z, CELL), bx = ox, bz = oz;
		double best = Double.MAX_VALUE, next = Double.MAX_VALUE;
		for (int cx = ox - 1; cx <= ox + 1; cx++) {
			for (int cz = oz - 1; cz <= oz + 1; cz++) {
				double far = Math.hypot(middleX(cx, cz) - x, middleZ(cx, cz) - z);
				if (far < best) {
					next = best;
					best = far;
					bx = cx;
					bz = cz;
				} else {
					next = Math.min(next, far);
				}
			}
		}
		// (half the way across the crack to the plate beside it, and a ragged edge)
		double in = (next - best) / 2.0 - CRACK_LEAST - CRACK_MORE * at(4, x >> 1, z >> 1);
		return new Spot(bx, bz, in, x - Mth.floor(middleX(bx, bz)), z - Mth.floor(middleZ(bx, bz)));
	}

	private static int height(int cx, int cz) {
		return MIDDLE + (int) Math.round(9.0 * Math.sin(cx * 0.55) * Math.cos(cz * 0.47) + 2.0 * at(5, cx, cz));
	}

	/** The ground's top block at {@code (x, z)}, or {@link #NONE}. */
	static int top(int x, int z) {
		Spot spot = spot(x, z);
		return spot.in < 0.0 || missing(spot.cx, spot.cz) ? NONE : height(spot.cx, spot.cz);
	}

	/** On top of the plate nearest {@code (x, z)}, at its middle, where nothing stands. */
	static BlockPos near(int x, int z) {
		int ox = Math.floorDiv(x, CELL), oz = Math.floorDiv(z, CELL);
		BlockPos best = null;
		double least = Double.MAX_VALUE;
		for (int cx = ox - 3; cx <= ox + 3; cx++) {
			for (int cz = oz - 3; cz <= oz + 3; cz++) {
				int mx = Mth.floor(middleX(cx, cz)), mz = Mth.floor(middleZ(cx, cz));
				double far = Math.hypot(mx - x, mz - z);
				if (far < least && top(mx, mz) != NONE) {
					least = far;
					best = new BlockPos(mx, top(mx, mz) + 1, mz);
				}
			}
		}
		return best == null ? new BlockPos(x, MIDDLE + 1, z) : best;
	}

	/** What's {@code up} blocks over the ground at {@code spot} (from 1): what's left of a house, a tower, pillars, a wood or a ship's ribs. */
	private static BlockState stands(Spot spot, Off off, int x, int z, int up) {
		int kind = (int) (at(6, spot.cx, spot.cz) * 7.0), ax = Math.abs(spot.dx), az = Math.abs(spot.dz);
		double broken = at(7, x, z);
		return switch (kind) {
			case 0, 1 -> {
				// four walls, most of them down
				boolean wall = ax == 6 && az <= 5 || az == 5 && ax <= 6;
				yield wall && up <= 1 + (int) (broken * broken * 5.0) && !(az == 5 && ax <= 1) ? ax == 6 && az == 5 ? off.posts : off.walls : null;
			}
			case 2 -> {
				// a stump of a tower
				boolean wall = ax == 4 && az <= 4 || az == 4 && ax <= 4;
				yield wall && up <= 7 + (int) (broken * 6.0) + (spot.dx + spot.dz) / 2 && !(up <= 3 && spot.dx == 4 && az <= 1) && !(up % 4 == 3 && (ax + az) % 2 == 1) ? off.walls : null;
			}
			case 3 -> ax % 5 == 0 && az % 5 == 0 && ax + az > 4 && ax <= 10 && az <= 10 && up <= 1 + (int) (broken * 7.0) ? off.posts : null;
			case 4 -> ax + az > 3 && at(8, x, z) < 0.035 && up <= 2 + (int) (broken * 6.0) ? off.posts : null;
			case 5 -> {
				// ribs, curving up out of the ground
				int rib = Math.max(0, up - 1);
				yield Math.floorMod(spot.dx, 4) == 0 && ax <= 12 && az == 7 - rib * rib / 14 && up <= 9 && broken < 0.9 && az > 2
					? off.posts.hasProperty(RotatedPillarBlock.AXIS) ? off.posts.setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y) : off.posts : null;
			}
			default -> null;
		};
	}

	// ---------------------------------------------------------------- laying it

	@Override
	public CompletableFuture<ChunkAccess> createBiomes(RandomState randomState, Blender blender, StructureManager structures, ChunkAccess chunk) {
		return CompletableFuture.completedFuture(chunk);
	}

	@Override
	public CompletableFuture<ChunkAccess> buildTerrain(ChunkAccess chunk, Blender blender, RandomState randomState, StructureManager structures,
		BiomeManager manager, WorldGenRegion region, Set<Holder<Biome>> possibleBiomes) {
		LevelChunkSection[] sections = chunk.getSections();
		for (LevelChunkSection section : sections) {
			section.acquire();
		}
		try {
			int low = chunk.getMinY();
			for (int i = 0; i < 256; i++) {
				int x = chunk.getPos().getMinBlockX() + (i & 15), z = chunk.getPos().getMinBlockZ() + (i >> 4);
				Spot spot = spot(x, z);
				if (spot.in < 0.0 || missing(spot.cx, spot.cz)) {
					continue;
				}
				Off off = WORLDS[(int) (at(9, spot.cx, spot.cz) * WORLDS.length)];
				int top = height(spot.cx, spot.cz), bottom = top - EDGE - (int) (THICK * Math.min(1.0, spot.in / 11.0) * (0.75 + 0.25 * at(10, x, z)));
				for (int y = bottom; y <= top; y++) {
					put(sections, low, x, y, z, y == top ? off.top : y > top - 3 ? off.under : off.rest);
				}
				for (int up = 1; up <= 18; up++) {
					BlockState state = stands(spot, off, x, z, up);
					if (state != null) {
						put(sections, low, x, top + up, z, state);
					}
				}
			}
			for (int s = 0; s < sections.length; s++) {
				sections[s].fillBiomesFromNoise((qx, qy, qz) -> this.biome, chunk.getPos().getMinBlockX() >> 2, chunk.getMinSectionY() + s << 2, chunk.getPos().getMinBlockZ() >> 2);
			}
		} finally {
			for (LevelChunkSection section : sections) {
				section.recalcBlockCounts();
				section.release();
			}
		}
		Heightmap.primeHeightmaps(chunk, EnumSet.of(Heightmap.Types.OCEAN_FLOOR_WG, Heightmap.Types.WORLD_SURFACE_WG));
		return CompletableFuture.completedFuture(chunk);
	}

	private static void put(LevelChunkSection[] sections, int low, int x, int y, int z, BlockState state) {
		int s = y - low >> 4;
		if (s >= 0 && s < sections.length) {
			sections[s].setBlockState(x & 15, y & 15, z & 15, state, false);
		}
	}

	@Override
	public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structures) {
	}

	@Override
	public ChunkGeneratorStructureState createState(HolderLookup<StructureSet> sets, RandomState randomState, long seed) {
		return ChunkGeneratorStructureState.createForFlat(randomState, seed, this.getOrigin(randomState), this.getBiomeSource(), Stream.empty());
	}

	@Override
	public void spawnOriginalMobs(WorldGenRegion region) {
	}

	@Override
	public int getSeaLevel() {
		return this.getMinY();
	}

	@Override
	public int getMinY() {
		return 0;
	}

	@Override
	public int getGenDepth() {
		return 256;
	}

	@Override
	public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor heights, RandomState randomState) {
		int top = top(x, z);
		return top == NONE ? heights.getMinY() : top + 1;
	}

	@Override
	public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor heights, RandomState randomState) {
		BlockState[] column = new BlockState[heights.getHeight()];
		Arrays.fill(column, Blocks.AIR.defaultBlockState());
		return new NoiseColumn(heights.getMinY(), column);
	}

	@Override
	public void addDebugScreenInfo(List<String> lines, RandomState randomState, BlockPos pos, SamplerContext context) {
	}
}
