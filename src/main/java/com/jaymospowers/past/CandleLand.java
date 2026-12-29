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
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.StairBlock;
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
import org.jspecify.annotations.Nullable;

/**
 * The {@link Candlehall} itself: one long hall with nothing round it. You come in at z 0. Along both walls are steps of little candles, a day
 * each ({@link #day}); down the middle a stand for every world ({@link #world}); two thirds of the way along, the keeper's table; and at the far
 * end the wall is open on the dark, with one huge candle standing in it.
 */
public final class CandleLand extends ChunkGenerator {
	public static final MapCodec<CandleLand> CODEC = RecordCodecBuilder.mapCodec(in -> in.group(
		Biome.CODEC.fieldOf("biome").forGetter(g -> g.biome)).apply(in, in.stable(CandleLand::new)));

	/** The floor, the hall's half width inside, how long it is, and the height of its walls and of its middle. */
	static final int FLOOR = 64, HALF = 13, END = 420, WALL = 14, HIGH = 21;
	/** How far apart the pillars are, how many steps of candles there are, and where the first candle is. */
	static final int PILLARS = 9, ROWS = 3, FIRST = 6;
	/** The worlds' stands: how far off the middle, where the first two are, and how far on the next. */
	static final int STANDS = 5, WORLDS = 12, NEXT = 7;
	/** The keeper's table, and the great candle. */
	static final BlockPos TABLE = new BlockPos(0, FLOOR + 1, 260), GREAT = new BlockPos(0, FLOOR + 1, END - 14);

	private final Holder<Biome> biome;

	private CandleLand(Holder<Biome> biome) {
		super(new FixedBiomeSource(biome));
		this.biome = biome;
	}

	@Override
	protected MapCodec<? extends ChunkGenerator> codec() {
		return CODEC;
	}

	/** Where the candle of the {@code index}th day kept is, or null past the last there's room for. */
	static @Nullable BlockPos day(int index) {
		if (index < 0) {
			return null;
		}
		int along = index / (ROWS * 2), rest = index % (ROWS * 2);
		// (PILLARS - 1 candles between one pillar and the next)
		int z = FIRST + along / (PILLARS - 1) * PILLARS + 1 + along % (PILLARS - 1);
		int row = rest / 2, side = rest % 2 == 0 ? -1 : 1;
		return z >= END - 30 ? null : new BlockPos(side * (HALF - ROWS + 1 + row), FLOOR + 2 + row, z);
	}

	/** Which day kept the candle at {@code pos} is, or -1. */
	static int day(BlockPos pos) {
		int row = Math.abs(pos.getX()) - (HALF - ROWS + 1), z = pos.getZ() - FIRST;
		if (row < 0 || row >= ROWS || pos.getY() != FLOOR + 2 + row || z < 0 || z % PILLARS == 0 || pos.getZ() >= END - 30) {
			return -1;
		}
		return (z / PILLARS * (PILLARS - 1) + z % PILLARS - 1) * ROWS * 2 + row * 2 + (pos.getX() < 0 ? 0 : 1);
	}

	/** Where the candle of the {@code index}th world stands. */
	static BlockPos world(int index) {
		return new BlockPos(index % 2 == 0 ? -STANDS : STANDS, FLOOR + 2, WORLDS + index / 2 * NEXT);
	}

	/** Which world's the candle at {@code pos} is, or -1. */
	static int world(BlockPos pos) {
		int z = pos.getZ() - WORLDS;
		return pos.getY() != FLOOR + 2 || Math.abs(pos.getX()) != STANDS || z < 0 || z % NEXT != 0 ? -1 : z / NEXT * 2 + (pos.getX() < 0 ? 0 : 1);
	}

	/** How many worlds have a stand. */
	static final int MANY = 48;

	private static BlockState of(Block block) {
		return block.defaultBlockState();
	}

	/** What's at {@code (x, y, z)}, or null for nothing. */
	private static @Nullable BlockState at(int x, int y, int z) {
		int ax = Math.abs(x), up = y - FLOOR;
		if (z < -2 || z > END + 2 || ax > HALF + 2 || up < -4) {
			return null;
		}
		boolean open = z >= END - 2;
		if (up <= 0) {
			// (broken off at the far end)
			if (z > END - 4 && Math.floorMod(x * 7 + z * 13, 5) < z - END + 4) {
				return null;
			}
			return up < 0 ? of(Blocks.BLACKSTONE) : ax <= 1 ? of(Blocks.POLISHED_BLACKSTONE) : z % PILLARS == FIRST % PILLARS ? of(Blocks.POLISHED_BLACKSTONE_BRICKS) : of(Blocks.DEEPSLATE_TILES);
		}
		int roof = WALL + (HALF + 1 - Math.min(ax, HALF + 1)) * (HIGH - WALL) / (HALF + 1);
		boolean pillar = Math.floorMod(z - FIRST, PILLARS) == 0;
		if (ax > HALF || up > roof || z < 0) {
			if (up > roof + 2 || open) {
				return null;
			}
			return of(up == WALL + 1 || Math.floorMod(x + y * 3 + z * 7, 11) == 0 ? Blocks.CHISELED_POLISHED_BLACKSTONE : Blocks.POLISHED_BLACKSTONE_BRICKS);
		}
		if (pillar && !open && (ax >= HALF - 1 || up == roof)) {
			return of(ax >= HALF - 1 && up == 1 || up == roof ? Blocks.CHISELED_POLISHED_BLACKSTONE : Blocks.POLISHED_BASALT);
		}
		// the steps the days stand on
		int row = ax - (HALF - ROWS + 1);
		if (row >= 0 && z > FIRST && z < END - 30 && up <= row + 1) {
			return of(up == row + 1 ? Blocks.DARK_OAK_PLANKS : Blocks.SPRUCE_PLANKS);
		}
		// a stand for each world
		if (up == 1 && world(new BlockPos(x, y + 1, z)) >= 0 && world(new BlockPos(x, y + 1, z)) < MANY) {
			return of(Blocks.CHISELED_POLISHED_BLACKSTONE);
		}
		// lights down the middle
		if (x == 0 && Math.floorMod(z, 18) == 9 && !open && up >= roof - 7) {
			return up == roof - 7 ? of(Blocks.LANTERN).setValue(LanternBlock.HANGING, true) : of(Blocks.IRON_CHAIN);
		}
		// the great candle, burnt a good way down
		int gx = x - GREAT.getX(), gz = z - GREAT.getZ(), round = gx * gx + gz * gz;
		if (round <= 10 && up <= 11) {
			boolean drip = round > 5 && up < 11 - Math.floorMod(gx * 5 + gz * 3, 7);
			if (round <= 5 || drip) {
				return of(up == 11 && round == 0 ? Blocks.COAL_BLOCK : Blocks.CALCITE);
			}
		}
		if (gx == 0 && gz == 0 && up <= 14) {
			return of(Blocks.SHROOMLIGHT);
		}
		return table(x - TABLE.getX(), up, z - TABLE.getZ());
	}

	/** The keeper's table and what's round it. */
	private static @Nullable BlockState table(int x, int up, int z) {
		int ax = Math.abs(x), az = Math.abs(z);
		if (up == 1) {
			if (ax <= 1 && az <= 2) {
				return of(Blocks.DARK_OAK_PLANKS);
			}
			if (ax == 3 && z == 0) {
				return of(Blocks.DARK_OAK_STAIRS).setValue(StairBlock.FACING, x > 0 ? Direction.EAST : Direction.WEST);
			}
			if (z == 5 && ax >= 2 && ax <= 6) {
				return of(Blocks.BOOKSHELF);
			}
			if (x == 4 && z == -3) {
				return of(Blocks.LECTERN).setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH);
			}
			if (x == -5 && z == -2) {
				return of(Blocks.CRAFTING_TABLE);
			}
			if (ax <= 5 && az <= 4) {
				return of(Blocks.CARPET.pick(DyeColor.GREEN));
			}
		}
		if (up == 2 && x == 0 && az == 1) {
			return of(Blocks.LANTERN);
		}
		if ((up == 2 || up == 3 && ax % 2 == 0) && z == 5 && ax >= 2 && ax <= 6) {
			return of(Blocks.BOOKSHELF);
		}
		return null;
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
			int low = chunk.getMinY(), cx = chunk.getPos().getMinBlockX(), cz = chunk.getPos().getMinBlockZ();
			if (cx <= HALF + 2 && cx + 15 >= -HALF - 2 && cz <= END + 2 && cz + 15 >= -2) {
				for (int i = 0; i < 256; i++) {
					int x = cx + (i & 15), z = cz + (i >> 4);
					for (int y = FLOOR - 4; y <= FLOOR + HIGH + 3; y++) {
						BlockState state = at(x, y, z);
						if (state != null) {
							sections[y - low >> 4].setBlockState(x & 15, y & 15, z & 15, state, false);
						}
					}
				}
			}
			for (int s = 0; s < sections.length; s++) {
				sections[s].fillBiomesFromNoise((qx, qy, qz) -> this.biome, cx >> 2, chunk.getMinSectionY() + s << 2, cz >> 2);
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
		return at(x, FLOOR, z) == null ? heights.getMinY() : FLOOR + 1;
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
