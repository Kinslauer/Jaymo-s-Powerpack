package com.jaymoskingdoms.longdefence;

import static com.jaymoskingdoms.films.LongDefenceGround.*;

import com.jaymoskingdoms.films.LongDefenceGround;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LeavesBlock;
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

/**
 * The land the night of the long defence is on ({@link LongDefence}): {@link LongDefenceGround} laid square to the world, {@code f} going south and {@code s}
 * east, with the Keep's gate open and its yard lived in; and past the edges of that, the same forest, hills and stream going on.
 */
public final class LongDefenceLand extends ChunkGenerator {
	public static final MapCodec<LongDefenceLand> CODEC = RecordCodecBuilder.mapCodec(in -> in.group(
		Biome.CODEC.fieldOf("biome").forGetter(g -> g.biome)).apply(in, in.stable(LongDefenceLand::new)));

	/** The height the road's at (where feet are), how deep the land goes, and how far a tree reaches from its foot. */
	static final int BASE = 64, DEEP = 24, REACH = 6;
	/** Past the edges: how far apart the trees are, and how high the hills. */
	private static final int APART = 7;
	private static final double HILLS = 15.0;

	private final Holder<Biome> biome;

	private LongDefenceLand(Holder<Biome> biome) {
		super(new FixedBiomeSource(biome));
		this.biome = biome;
	}

	@Override
	protected MapCodec<? extends ChunkGenerator> codec() {
		return CODEC;
	}

	private static BlockState of(Block block) {
		return block.defaultBlockState();
	}

	/** How far past the edges {@code (fw, s)} is; 0 within them. */
	private static double past(double fw, double s) {
		return Math.max(0.0, Math.max(Math.max(BACK - fw, fw - FRONT), Math.abs(s) - HALF));
	}

	private static boolean stream(double fw, double s) {
		return Math.abs(fw - LongDefenceGround.stream(s)) < WET;
	}

	/** How high the land stands over {@link #BASE} in the column {@code (x, z)}. */
	static int up(int x, int z) {
		double fw = z + 0.5, s = x + 0.5, past = past(fw, s);
		if (stream(fw, s)) {
			return 0;
		}
		double high = past <= 0.0 ? lie(fw, s) : step(0.0, 26.0, past) * step(3.0, 14.0, Math.abs(fw - LongDefenceGround.stream(s)))
			* Math.max(0.0, noise(fw, s, 37.0, 11) * HILLS + noise(fw, s, 12.0, 12) * 4.0 - 3.0);
		return (int)Math.round(high);
	}

	/** The ground of one column, and what grows on it. */
	private static void column(Sections to, int x, int z) {
		double fw = z + 0.5, s = x + 0.5;
		boolean wet = stream(fw, s);
		int top = BASE + up(x, z);
		to.put(x, BASE - DEEP, z, of(Blocks.BEDROCK));
		for (int y = BASE - DEEP + 1; y < top - 1; y++) {
			to.put(x, y, z, of(y < top - 4 ? Blocks.STONE : Blocks.DIRT));
		}
		if (wet) {
			to.put(x, top - 2, z, bed(fw, s));
			to.put(x, top - 1, z, Math.abs(s - road(fw)) < FORD_HALF ? ford(fw, s) : of(Blocks.WATER));
			return;
		}
		BlockState turf = top(fw, s);
		to.put(x, top - 1, z, turf);
		double roll = roll(fw, s);
		boolean near = Math.abs(s) < 12.0 && past(fw, s) <= 0.0;
		if ((turf.is(Blocks.GRASS_BLOCK) || turf.is(Blocks.PODZOL)) && roll < (near ? 0.12 : 0.34)) {
			to.put(x, top, z, of(turf.is(Blocks.PODZOL) && roll < 0.2 ? Blocks.FERN : Blocks.SHORT_GRASS));
		}
	}

	/** Every tree whose boughs could be over the chunk at {@code (cx, cz)}. */
	private static void wood(Sections to, int cx, int cz) {
		for (int n = 0; n < TREES.length; n++) {
			Tree tree = TREES[n];
			int x = Mth.floor(tree.s()), z = Mth.floor(tree.f());
			if (over(x, z, cx, cz)) {
				tree(to, tree, x, z, new Random(n * 7_919L + 13L));
			}
		}
		for (int i = Math.floorDiv(cx - REACH, APART); i <= Math.floorDiv(cx + 15 + REACH, APART); i++) {
			for (int j = Math.floorDiv(cz - REACH, APART); j <= Math.floorDiv(cz + 15 + REACH, APART); j++) {
				Random rnd = new Random(i * 341_873_128_712L + j * 132_897_987_541L);
				rnd.nextInt();
				int x = i * APART + rnd.nextInt(APART - 1), z = j * APART + rnd.nextInt(APART - 1);
				boolean spruce = rnd.nextInt(3) != 0;
				if (past(z + 0.5, x + 0.5) > 1.0 && over(x, z, cx, cz) && Math.abs(x + 0.5 - road(z + 0.5)) > 4.0) {
					tree(to, new Tree(z + 0.5, x + 0.5, spruce ? 11 + rnd.nextInt(9) : 8 + rnd.nextInt(5), spruce, -1), x, z, rnd);
				}
			}
		}
	}

	private static boolean over(int x, int z, int cx, int cz) {
		return x >= cx - REACH && x <= cx + 15 + REACH && z >= cz - REACH && z <= cz + 15 + REACH;
	}

	private static void tree(Sections to, Tree tree, int x, int z, Random rnd) {
		if (stream(tree.f(), tree.s())) {
			return;
		}
		boolean big = tree.tall() > 15 && rnd.nextBoolean();
		BlockState log = of(tree.spruce() ? Blocks.SPRUCE_LOG : rnd.nextBoolean() ? Blocks.DARK_OAK_LOG : Blocks.OAK_LOG);
		int foot = BASE + up(x, z);
		if (big) {
			// (its other three feet, where the ground falls away)
			for (int i = 1; i < 4; i++) {
				for (int y = BASE + up(x + (i & 1), z + (i >> 1)); y < foot; y++) {
					to.put(x + (i & 1), y, z + (i >> 1), log);
				}
			}
		}
		grow(tree, big, log, 0, rnd, (dx, y, dz, state) -> {
			boolean leaf = state.getBlock() instanceof LeavesBlock;
			if (!leaf || to.empty(x + dx, foot + y, z + dz)) {
				to.put(x + dx, foot + y, z + dz, leaf ? state.setValue(LeavesBlock.PERSISTENT, true) : state);
			}
		});
	}

	/** The torches up the road, the Keep, and what's in its yard. */
	private static void built(Sections to) {
		for (double[] post : POSTS) {
			int x = Mth.floor(road(post[0]) + post[1] * POST_OFF), z = Mth.floor(post[0]), y = BASE + up(x, z);
			to.put(x, y, z, of(Blocks.SPRUCE_FENCE));
			to.put(x, y + 1, z, of(Blocks.TORCH));
		}
		keep((fw, y, s, state) -> to.put(s, BASE + y, fw, state));
		int ground = BASE + RISE;
		// the gate's leaves are back against the passage's walls
		box(to, -2, 2, ground, ground + 5, KEEP + 1, KEEP + 1, of(Blocks.AIR));
		box(to, -2, -2, ground, ground + 3, KEEP - 1, KEEP + 1, of(Blocks.DARK_OAK_PLANKS));
		box(to, 2, 2, ground, ground + 3, KEEP - 1, KEEP + 1, of(Blocks.DARK_OAK_PLANKS));
		// stairs up to the wall's walk, either side
		for (int side = -1; side <= 1; side += 2) {
			for (int i = 0; i < WALL; i++) {
				for (int z = KEEP - 3; z < KEEP - 1; z++) {
					box(to, side * (9 + i), side * (9 + i), ground, ground + i - 1, z, z, of(Blocks.STONE_BRICKS));
					to.put(side * (9 + i), ground + i, z, of(Blocks.STONE_BRICK_STAIRS).setValue(StairBlock.FACING, side > 0 ? Direction.EAST : Direction.WEST));
				}
			}
		}
		// the great tower's door, and its hall: a fire's worth of light, and straw for the hurt
		box(to, -1, 1, ground, ground + 2, KEEP - 12, KEEP - 12, of(Blocks.AIR));
		box(to, -7, 7, ground - 1, ground - 1, KEEP - 25, KEEP - 13, of(Blocks.SPRUCE_PLANKS));
		box(to, -7, 7, ground, ground + 7, KEEP - 25, KEEP - 13, of(Blocks.AIR));
		box(to, -7, 7, ground + 8, ground + 8, KEEP - 25, KEEP - 13, of(Blocks.SPRUCE_PLANKS));
		for (int z = KEEP - 23; z <= KEEP - 15; z += 4) {
			for (int side = -1; side <= 1; side += 2) {
				to.put(side * 6, ground, z, of(Blocks.HAY_BLOCK));
				to.put(side * 7, ground, z, of(Blocks.HAY_BLOCK));
			}
			to.put(0, ground + 7, z, of(Blocks.LANTERN).setValue(LanternBlock.HANGING, true));
		}
		// the yard
		for (int[] at : new int[][] {{-13, -15}, {12, -17}, {14, -16}, {-17, -9}}) {
			to.put(at[0], ground, KEEP + at[1], of(Blocks.HAY_BLOCK));
		}
		for (int[] at : new int[][] {{-8, -9}, {8, -9}, {-16, -18}, {16, -20}}) {
			to.put(at[0], ground, KEEP + at[1], of(Blocks.SPRUCE_FENCE));
			to.put(at[0], ground + 1, KEEP + at[1], of(Blocks.TORCH));
		}
	}

	private static void box(Sections to, int x0, int x1, int y0, int y1, int z0, int z1, BlockState state) {
		for (int x = x0; x <= x1; x++) {
			for (int y = y0; y <= y1; y++) {
				for (int z = z0; z <= z1; z++) {
					to.put(x, y, z, state);
				}
			}
		}
	}

	/** One chunk's blocks; what falls outside it is left out. */
	private record Sections(LevelChunkSection[] all, int low, int cx, int cz) {
		void put(int x, int y, int z, BlockState state) {
			if (x >= this.cx && x < this.cx + 16 && z >= this.cz && z < this.cz + 16 && y >= this.low && y - this.low >> 4 < this.all.length) {
				this.all[y - this.low >> 4].setBlockState(x & 15, y & 15, z & 15, state, false);
			}
		}

		/** Whether there's nothing at that spot but air or grass (and whether it's this chunk's at all). */
		boolean empty(int x, int y, int z) {
			if (x < this.cx || x >= this.cx + 16 || z < this.cz || z >= this.cz + 16 || y < this.low || y - this.low >> 4 >= this.all.length) {
				return false;
			}
			BlockState state = this.all[y - this.low >> 4].getBlockState(x & 15, y & 15, z & 15);
			return state.isAir() || state.is(Blocks.SHORT_GRASS) || state.is(Blocks.FERN);
		}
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
			int cx = chunk.getPos().getMinBlockX(), cz = chunk.getPos().getMinBlockZ();
			Sections to = new Sections(sections, chunk.getMinY(), cx, cz);
			for (int i = 0; i < 256; i++) {
				column(to, cx + (i & 15), cz + (i >> 4));
			}
			wood(to, cx, cz);
			if (cx <= 30 && cx + 15 >= -30 && cz <= 0 && cz + 15 >= KEEP - 30) {
				built(to);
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
		return BASE;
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
		return BASE + up(x, z);
	}

	@Override
	public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor heights, RandomState randomState) {
		BlockState[] column = new BlockState[heights.getHeight()];
		Arrays.fill(column, Blocks.AIR.defaultBlockState());
		Arrays.fill(column, BASE - DEEP - heights.getMinY(), BASE + up(x, z) - heights.getMinY(), Blocks.STONE.defaultBlockState());
		return new NoiseColumn(heights.getMinY(), column);
	}

	@Override
	public void addDebugScreenInfo(List<String> lines, RandomState randomState, BlockPos pos, SamplerContext context) {
	}
}
