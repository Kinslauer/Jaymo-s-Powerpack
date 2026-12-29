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
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.WeatheringCopper;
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
 * The city the Tinkerer built his ships in, far ahead and still alive ({@link TinkererYears}): white towers with gardens on their shoulders, wide streets with
 * trees and lamps, parks between, going on and on. You come out on the plaza in the middle of it; his yard ({@link #YARD}) is across the street, to the south, a
 * long open floor under ribs with a glass roof at its far end, and the big ship he never lets anyone see the drawings of on the slip there.
 */
public final class YearsLand extends ChunkGenerator {
	public static final MapCodec<YearsLand> CODEC = RecordCodecBuilder.mapCodec(in -> in.group(
		Biome.CODEC.fieldOf("biome").forGetter(g -> g.biome)).apply(in, in.stable(YearsLand::new)));

	/** Where feet are; how deep the ground goes; a block of the city, and how far from its middle its lot and its pavement reach. */
	static final int FLOOR = 64, DEEP = 20, BLOCK = 64, LOT = 24, PATH = 26;
	/** How high the tallest tower may be, and a storey. */
	private static final int TALLEST = 118, STOREY = 5;
	/** The yard: where it begins and ends (z), and from where it's roofed. */
	static final int YARD = 39, YARD_ENDS = 152, ROOFED = 104, ARCH = 28;
	/** The berths: how far off the middle, where the first two are and how far on the next, and how many a side. */
	static final int BERTH = 14, BERTHS = 48, NEXT = 15, SIDES = 4;
	/** The big ship: from where to where it lies (z), how high its middle is, and how far round. */
	private static final int SHIP = 108, SHIP_ENDS = 148, SHIP_UP = 11;
	private static final double SHIP_ROUND = 7.6;

	private final Holder<Biome> biome;

	private YearsLand(Holder<Biome> biome) {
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

	private static BlockState paint(DyeColor colour) {
		return of(Blocks.CONCRETE.pick(colour));
	}

	/** Where the {@code i}th berth is. */
	static BlockPos berth(int i) {
		return new BlockPos(i % 2 == 0 ? -BERTH : BERTH, FLOOR, BERTHS + i / 2 * NEXT);
	}

	/** One block of the city's own number, the same every time. */
	private static int number(int i, int j) {
		long n = i * 0x9E3779B97F4A7C15L + j * 0xC2B2AE3D27D4EB4FL + 0x51ED27L;
		n = (n ^ n >>> 31) * 0xBF58476D1CE4E5B9L;
		return (int)(n >>> 33);
	}

	/** One column of the city: what stands on the ground at {@code (x, z)}, from {@code FLOOR - 1} up. {@code out} is filled from its bottom; how much of it is. */
	private static int column(int x, int z, @Nullable BlockState[] out) {
		int i = Math.floorDiv(x + BLOCK / 2, BLOCK), j = Math.floorDiv(z + BLOCK / 2, BLOCK), lx = x - i * BLOCK, lz = z - j * BLOCK;
		int ax = Math.abs(lx), az = Math.abs(lz), out1 = Math.max(ax, az);
		if (ax <= LOT && i == 0 && z >= YARD && z <= YARD_ENDS) {
			return yard(lx, z, out);
		}
		if (out1 > PATH) {
			// the street: a dashed line down its middle, stripes over it at the corners
			boolean corner = ax > PATH && az > PATH, line = !corner && out1 >= BLOCK / 2 - 1 && Math.floorMod(ax > az ? z : x, 8) < 4;
			boolean stripes = !corner && Math.min(ax, az) >= PATH - 3 && Math.min(ax, az) <= PATH - 1 && Math.floorMod(ax > az ? x : z, 2) == 0;
			out[0] = paint(line || stripes ? DyeColor.WHITE : DyeColor.GRAY);
			return 1 + trees(ax, az, lx, lz, out);
		}
		if (out1 > LOT) {
			out[0] = of(out1 == PATH ? Blocks.POLISHED_ANDESITE : Blocks.SMOOTH_STONE);
			int along = ax > az ? lz : lx;
			if (out1 == PATH - 1 && Math.floorMod(along, 16) == 0 && Math.min(ax, az) < LOT) {
				// a lamp
				for (int up = 1; up <= 4; up++) {
					out[up] = of(up == 4 ? Blocks.SEA_LANTERN : Blocks.QUARTZ_PILLAR);
				}
				return 5;
			}
			return 1 + trees(ax, az, lx, lz, out);
		}
		int n = number(i, j);
		if (i == 0 && j == 0) {
			return plaza(lx, lz, out);
		}
		int trees = trees(ax, az, lx, lz, out);
		int built = n % 10 < 2 ? park(lx, lz, n, out) : tower(lx, lz, n, Math.max(Math.abs(i), Math.abs(j)), out);
		return Math.max(built, trees + 1);
	}

	/** The trees along the pavement: a trunk where one stands, and boughs round it. How high they go. */
	private static int trees(int ax, int az, int lx, int lz, @Nullable BlockState[] out) {
		int high = 0;
		for (int side = 0; side < 2; side++) {
			int off = (side == 0 ? ax : az) - (PATH - 1), along = Math.floorMod(side == 0 ? lz : lx, 16) - 8;
			if ((side == 0 ? az : ax) > LOT - 4 || off * off + along * along > 9) {
				continue;
			}
			for (int up = 1; up <= 8; up++) {
				if (off == 0 && along == 0 && up <= 5) {
					out[up] = of(Blocks.CHERRY_LOG);
				} else if (off * off + along * along + (up - 6) * (up - 6) * 1.6 <= 7.5) {
					out[up] = of(Blocks.CHERRY_LEAVES).setValue(LeavesBlock.PERSISTENT, true);
				}
				high = 8;
			}
		}
		return high;
	}

	private static int plaza(int lx, int lz, @Nullable BlockState[] out) {
		int round = lx * lx + lz * lz;
		double far = Math.sqrt(round);
		out[0] = of(far < 22.5 && (int)far % 6 == 0 ? Blocks.CUT_COPPER.waxed().pick(WeatheringCopper.WeatherState.OXIDIZED) : (lx + lz & 1) == 0 ? Blocks.SMOOTH_QUARTZ : Blocks.CALCITE);
		if (far > 23.5) {
			out[0] = of(Blocks.MOSS_BLOCK);
			if (Math.floorMod(lx * 5 + lz * 3, 7) == 0) {
				out[1] = of(Math.floorMod(lx, 3) == 0 ? Blocks.FLOWERING_AZALEA : Blocks.AZALEA);
				return 2;
			}
			return 1;
		}
		if (round <= 30) {
			// the fountain
			out[0] = of(Blocks.QUARTZ_BRICKS);
			if (round > 20) {
				out[1] = of(Blocks.QUARTZ_BRICKS);
				return 2;
			}
			if (round <= 1) {
				for (int up = 1; up <= 5; up++) {
					out[up] = of(up == 5 ? Blocks.SEA_LANTERN : Blocks.QUARTZ_PILLAR);
				}
				return 6;
			}
			out[1] = of(Blocks.WATER);
			return 2;
		}
		return 1;
	}

	private static int park(int lx, int lz, int n, @Nullable BlockState[] out) {
		int px = lx - (n >> 4) % 9 + 4, pz = lz - (n >> 8) % 9 + 4;
		double pond = px * px / 90.0 + pz * pz / 50.0;
		if (pond < 1.0) {
			out[0] = of(Blocks.WATER);
			return 1;
		}
		boolean path = Math.abs(lx) <= 1 || Math.abs(lz) <= 1;
		out[0] = of(pond < 1.35 ? Blocks.SMOOTH_STONE : path ? Blocks.CALCITE : Blocks.GRASS_BLOCK);
		int high = 1;
		// four great trees, one to a corner
		int tx = Math.abs(lx) - 15, tz = Math.abs(lz) - 15, off = tx * tx + tz * tz;
		if (off <= 30) {
			for (int up = 1; up <= 12; up++) {
				if (off == 0 && up <= 8) {
					out[up] = of(Blocks.CHERRY_LOG);
				} else if (off + (up - 9) * (up - 9) * 3.0 <= 27.0) {
					out[up] = of(Blocks.CHERRY_LEAVES).setValue(LeavesBlock.PERSISTENT, true);
				}
			}
			high = 13;
		}
		if (out[0].is(Blocks.GRASS_BLOCK) && out[1] == null && Math.floorMod(lx * 31 + lz * 17 + n, 9) < 2) {
			out[1] = of(Math.floorMod(lx + lz, 3) == 0 ? Blocks.OXEYE_DAISY : Blocks.SHORT_GRASS);
			high = Math.max(high, 2);
		}
		return high;
	}

	/** Whether {@code (lx, lz)} is within {@code far} of a tower's middle, as that tower goes: square, round or eight-sided. */
	private static boolean within(int shape, int lx, int lz, int far) {
		int ax = Math.abs(lx), az = Math.abs(lz);
		return switch (shape) {
			case 0 -> Math.max(ax, az) <= far;
			case 1 -> ax * ax + az * az <= far * far + far;
			default -> Math.max(ax, az) <= far && ax + az <= far * 3 / 2;
		};
	}

	/** A tower: storeys of glass between white floors, narrower twice on the way up, with a garden on each shoulder; a ladder up the middle. */
	private static int tower(int lx, int lz, int n, int off, @Nullable BlockState[] out) {
		int shape = (n >> 3) % 3, wide = 16 + (n >> 5) % 7;
		int storeys = (n >> 9) % 5 == 0 ? 3 : 7 + (n >> 12) % 13 + (off <= 2 ? 3 : 0), high = Math.min(TALLEST, storeys * STOREY), third = Math.max(1, (storeys + 2) / 3) * STOREY;
		DyeColor glass = new DyeColor[] {DyeColor.LIGHT_BLUE, DyeColor.CYAN, DyeColor.LIGHT_BLUE, DyeColor.WHITE}[(n >> 16) % 4];
		out[0] = of(Blocks.SMOOTH_QUARTZ);
		int top = 1;
		for (int up = 1; up <= high; up++) {
			int step = (up - 1) / third, far = wide - step * 4;
			if (!within(shape, lx, lz, far)) {
				if (within(shape, lx, lz, far + 4) && step > 0 && (up - 1) % third == 0) {
					// (on the shoulder of the one under it)
					out[up - 1] = of(Blocks.MOSS_BLOCK);
					if (Math.floorMod(lx * 7 + lz * 11 + n, 5) == 0) {
						out[up] = of(Math.floorMod(lx, 2) == 0 ? Blocks.FLOWERING_AZALEA : Blocks.AZALEA);
						top = up + 1;
					}
				}
				break;
			}
			top = up + 1;
			boolean floor = up % STOREY == 0, shell = !within(shape, lx, lz, far - 1);
			if (shell) {
				boolean door = up <= 3 && step == 0 && Math.min(Math.abs(lx), Math.abs(lz)) <= 1, rib = Math.floorMod(lx, 6) == 0 && Math.floorMod(lz, 6) == 0 || Math.floorMod(lx + lz, 6) == 0;
				out[up] = door ? null : floor ? paint(DyeColor.WHITE) : rib ? of(Blocks.QUARTZ_BLOCK) : of(Blocks.STAINED_GLASS.pick(glass));
			} else if (lx == 0 && lz == 0) {
				out[up] = of(Blocks.QUARTZ_PILLAR);
			} else if (lx == 0 && lz == 1) {
				out[up] = of(Blocks.LADDER).setValue(LadderBlock.FACING, Direction.SOUTH);
			} else if (floor) {
				out[up] = of(Math.floorMod(lx, 6) == 3 && Math.floorMod(lz, 6) == 3 ? Blocks.SEA_LANTERN : Blocks.SMOOTH_QUARTZ);
			}
		}
		if (lx == 0 && lz == 0 && top > high) {
			for (int up = high + 1; up <= high + 9; up++) {
				out[up] = of(up == high + 9 ? Blocks.SEA_LANTERN : up > high + 5 ? Blocks.LIGHTNING_ROD.waxed().unaffected() : Blocks.QUARTZ_PILLAR);
			}
			top = high + 10;
		}
		return top;
	}

	/** The Tinkerer's yard. */
	private static int yard(int lx, int z, @Nullable BlockState[] out) {
		int ax = Math.abs(lx), top = 1;
		out[0] = paint(DyeColor.LIGHT_GRAY);
		for (int i = 0; i < SIDES; i++) {
			int bz = z - BERTHS - i * NEXT, off = (ax - BERTH) * (ax - BERTH) + bz * bz;
			if (off <= 30) {
				out[0] = off > 20 ? paint(DyeColor.YELLOW) : of(Blocks.POLISHED_DEEPSLATE);
			}
		}
		if (ax == LOT && z % 8 != 0) {
			out[1] = of(Blocks.IRON_BARS);
			top = 2;
		}
		// the ribs over it, and the glass
		int roof = (int)Math.round(ARCH * Math.sqrt(1.0 - ax * ax / ((LOT + 0.6) * (LOT + 0.6)))), next = ax >= LOT ? 0 : (int)Math.round(ARCH * Math.sqrt(1.0 - (ax + 1) * (ax + 1) / ((LOT + 0.6) * (LOT + 0.6))));
		if (z % 8 == 0 || z >= ROOFED) {
			for (int up = Math.max(1, Math.min(roof, next + 1)); up <= roof; up++) {
				out[up] = z % 8 == 0 ? of(Blocks.CUT_COPPER.waxed().unaffected()) : of(Blocks.STAINED_GLASS.pick(DyeColor.WHITE));
			}
			top = Math.max(top, roof + 1);
			if (z % 8 == 0 && ax == 0) {
				out[roof - 1] = of(Blocks.SEA_LANTERN);
			}
		}
		if (z >= SHIP && z <= SHIP_ENDS && ax <= 9) {
			double t = (z - SHIP + 0.5) / (SHIP_ENDS - SHIP + 1.0), round = SHIP_ROUND * Math.pow(Math.sin(Math.PI * Math.min(1.0, t * 0.85 + 0.08)), 0.55);
			for (int up = 2; up < 21; up++) {
				int dy = up - SHIP_UP;
				double d = Math.sqrt(lx * lx + dy * dy * 1.5);
				if (Math.abs(d - round) < 0.62 || dy == 0 && ax < round && z > SHIP + 22) {
					boolean rib = z % 4 == 0, planked = z > SHIP + 17 && (dy < 3 || z > SHIP + 27);
					if (rib || planked || dy == 0) {
						out[up] = dy == 0 && d < round - 0.62 ? of(Blocks.SMOOTH_STONE) : rib ? of(Blocks.COPPER_BLOCK.waxed().unaffected()) : dy == 2 || dy == 1 ? of(Blocks.STAINED_GLASS.pick(DyeColor.LIGHT_BLUE)) : paint(DyeColor.WHITE);
						top = Math.max(top, up + 1);
					}
				}
			}
			// what it stands on
			if (z % 8 == 4 && ax == 4) {
				for (int up = 1; up < 21 && out[up] == null; up++) {
					out[up] = of(Blocks.IRON_BARS);
				}
			}
		}
		return top;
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
			BlockState[] out = new BlockState[TALLEST + 16];
			for (int i = 0; i < 256; i++) {
				int x = cx + (i & 15), z = cz + (i >> 4);
				for (int y = FLOOR - DEEP; y < FLOOR - 1; y++) {
					sections[y - low >> 4].setBlockState(x & 15, y & 15, z & 15, of(y == FLOOR - DEEP ? Blocks.BEDROCK : y < FLOOR - 4 ? Blocks.STONE : Blocks.DIRT), false);
				}
				Arrays.fill(out, null);
				column(x, z, out);
				for (int up = 0; up < out.length; up++) {
					if (out[up] != null) {
						int y = FLOOR - 1 + up;
						sections[y - low >> 4].setBlockState(x & 15, y & 15, z & 15, out[up], false);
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
		return FLOOR - 1 + column(x, z, new BlockState[TALLEST + 16]);
	}

	@Override
	public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor heights, RandomState randomState) {
		BlockState[] column = new BlockState[heights.getHeight()];
		Arrays.fill(column, Blocks.AIR.defaultBlockState());
		Arrays.fill(column, FLOOR - DEEP - heights.getMinY(), FLOOR - heights.getMinY(), Blocks.STONE.defaultBlockState());
		return new NoiseColumn(heights.getMinY(), column);
	}

	@Override
	public void addDebugScreenInfo(List<String> lines, RandomState randomState, BlockPos pos, SamplerContext context) {
	}
}
