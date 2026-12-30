package com.jaymospowers.power.zfighter.farwatch.hold;

import com.jaymospowers.past.CaseRoom;
import com.jaymospowers.power.zfighter.farwatch.Farwatch;
import com.jaymospowers.power.zfighter.farwatch.hold.HoldPlan.Stuff;
import com.jaymospowers.wreaths.WreathBlocks;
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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.SlabType;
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
 * The {@link HoldPlan} in blocks: black stone, walnut and brass. A chunk of it is laid as somebody comes near, off the server's own thread like
 * any other land.
 */
public final class HoldLand extends ChunkGenerator {
	public static final MapCodec<HoldLand> CODEC = RecordCodecBuilder.mapCodec(in -> in.group(
		Biome.CODEC.fieldOf("biome").forGetter(g -> g.biome)).apply(in, in.stable(HoldLand::new)));

	/** How high in the world the plan's y 0 is. */
	public static final int BASE = 128;
	private static final Direction[] WAYS = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
	private static final BooleanProperty[] SIDES = {BlockStateProperties.NORTH, BlockStateProperties.EAST, BlockStateProperties.SOUTH, BlockStateProperties.WEST};
	/** What a rail or a set of bars holds on to. */
	private static final Set<Stuff> SOLID = EnumSet.of(Stuff.ROCK, Stuff.WALL, Stuff.PILLAR, Stuff.FLOOR, Stuff.RUNNER, Stuff.CEILING, Stuff.BRASS, Stuff.LAMP, Stuff.WINDOW,
		Stuff.SHELF, Stuff.DRAWERS, Stuff.PLANKS, Stuff.STAR);

	private final Holder<Biome> biome;

	private HoldLand(Holder<Biome> biome) {
		super(new FixedBiomeSource(biome));
		this.biome = biome;
	}

	@Override
	protected MapCodec<? extends ChunkGenerator> codec() {
		return CODEC;
	}

	/** The plan, with a place at the table for each of them. */
	public static HoldPlan plan() {
		return HoldPlan.of(Farwatch.Who.values().length);
	}

	/** Each kind of stuff as a block, but for how it joins on to what's beside it. */
	private static final class Look {
		static final BlockState[] OF = new BlockState[Stuff.values().length];

		static {
			for (Stuff stuff : Stuff.values()) {
				OF[stuff.ordinal()] = of(stuff);
			}
		}

		private static BlockState named(String id) {
			return BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(id)).defaultBlockState();
		}

		private static BlockState of(Stuff stuff) {
			if (stuff.way() >= 0) {
				Direction way = WAYS[stuff.way()];
				BlockState state = switch (stuff) {
					case SEAT_N, SEAT_E, SEAT_S, SEAT_W -> Blocks.DARK_OAK_STAIRS.defaultBlockState();
					case STAIR_N, STAIR_E, STAIR_S, STAIR_W -> Blocks.DEEPSLATE_TILE_STAIRS.defaultBlockState();
					case HEAD_N, HEAD_E, HEAD_S, HEAD_W -> Blocks.BED.pick(DyeColor.GRAY).defaultBlockState().setValue(BlockStateProperties.BED_PART, BedPart.HEAD);
					case FOOT_N, FOOT_E, FOOT_S, FOOT_W -> Blocks.BED.pick(DyeColor.GRAY).defaultBlockState().setValue(BlockStateProperties.BED_PART, BedPart.FOOT);
					case BOARD_N, BOARD_E, BOARD_S, BOARD_W -> CaseRoom.BOARD.defaultBlockState();
					default -> Blocks.LECTERN.defaultBlockState();
				};
				return state.setValue(BlockStateProperties.HORIZONTAL_FACING, way);
			}
			return switch (stuff) {
				case ROCK -> Blocks.BLACKSTONE.defaultBlockState();
				case WALL -> Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
				case PILLAR -> Blocks.POLISHED_DEEPSLATE.defaultBlockState();
				case FLOOR -> Blocks.DEEPSLATE_TILES.defaultBlockState();
				case RUNNER -> Blocks.DYED_TERRACOTTA.pick(DyeColor.BLUE).defaultBlockState();
				case CEILING -> Blocks.DEEPSLATE_BRICKS.defaultBlockState();
				case BRASS -> Blocks.CUT_COPPER.waxed().unaffected().defaultBlockState();
				case LAMP -> Blocks.SHROOMLIGHT.defaultBlockState();
				case WINDOW -> Blocks.OCHRE_FROGLIGHT.defaultBlockState();
				case GLASS -> Blocks.GLASS.defaultBlockState();
				case RAIL -> named("waxed_copper_bars");
				case SHELF -> Blocks.BOOKSHELF.defaultBlockState();
				case DRAWERS -> Blocks.CHISELED_BOOKSHELF.defaultBlockState();
				case DESK -> Blocks.DARK_OAK_SLAB.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, SlabType.TOP);
				case PLANKS -> Blocks.DARK_OAK_PLANKS.defaultBlockState();
				case BARS -> Blocks.IRON_BARS.defaultBlockState();
				case DOOR_GLASS -> Blocks.STAINED_GLASS.pick(DyeColor.PURPLE).defaultBlockState();
				case DOOR_LIGHT -> Blocks.PEARLESCENT_FROGLIGHT.defaultBlockState();
				case CORE -> (WreathBlocks.CITADEL_CORE != null ? WreathBlocks.CITADEL_CORE : Blocks.SEA_LANTERN).defaultBlockState();
				case CANDLE -> Blocks.CANDLE.defaultBlockState().setValue(BlockStateProperties.CANDLES, 3).setValue(BlockStateProperties.LIT, true);
				case CHAIN -> named("waxed_copper_chain");
				case LANTERN -> named("waxed_copper_lantern");
				case HANGING -> named("waxed_copper_lantern").setValue(BlockStateProperties.HANGING, true);
				case LEAVES -> Blocks.AZALEA_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
				case TRUNK -> Blocks.OAK_LOG.defaultBlockState();
				case GRASS -> Blocks.MOSS_BLOCK.defaultBlockState();
				case FLOWER -> Blocks.FLOWERING_AZALEA.defaultBlockState();
				case STAR -> Blocks.AMETHYST_BLOCK.defaultBlockState();
				case STEP -> Blocks.POLISHED_BLACKSTONE_SLAB.defaultBlockState();
				case POST -> Blocks.DARK_OAK_FENCE.defaultBlockState();
				case COUNTER -> Blocks.DARK_OAK_SLAB.defaultBlockState();
				case PAD -> Blocks.POLISHED_BLACKSTONE.defaultBlockState();
				case BARREL -> Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP);
				case BELL -> Blocks.BELL.defaultBlockState();
				case FURNACE -> Blocks.BLAST_FURNACE.defaultBlockState();
				case SMOKER -> Blocks.SMOKER.defaultBlockState();
				case ANVIL -> Blocks.ANVIL.defaultBlockState();
				case SMITHING -> Blocks.SMITHING_TABLE.defaultBlockState();
				case CRAFTING -> Blocks.CRAFTING_TABLE.defaultBlockState();
				case CAULDRON -> Blocks.WATER_CAULDRON.defaultBlockState().setValue(BlockStateProperties.LEVEL_CAULDRON, 3);
				case MAT -> Blocks.CARPET.pick(DyeColor.BLUE).defaultBlockState();
				case TARGET -> Blocks.TARGET.defaultBlockState();
				case WATER_JAR -> Blocks.DECORATED_POT.defaultBlockState();
				default -> Blocks.AIR.defaultBlockState();
			};
		}
	}

	/** A number of its own for each place, never less than 0. */
	private static int mixed(int x, int y, int z) {
		int k = x * 374761393 + y * 668265263 + z * 1274126177;
		k = (k ^ k >>> 13) * 1274126177;
		return (k ^ k >>> 16) & 0x7fffffff;
	}

	/** What the plan has at (x, y, z), as it stands when it's new. */
	public static BlockState state(HoldPlan plan, int x, int y, int z) {
		Stuff stuff = plan.at(x, y, z);
		BlockState look = Look.OF[stuff.ordinal()];
		return switch (stuff) {
			case ROCK -> switch (mixed(x, y, z) % 9) {
				case 0, 1 -> Blocks.SMOOTH_BASALT.defaultBlockState();
				case 2 -> Blocks.COBBLED_DEEPSLATE.defaultBlockState();
				case 3 -> Blocks.TUFF.defaultBlockState();
				default -> look;
			};
			case WALL -> mixed(x, y, z) % 40 == 0 ? Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS.defaultBlockState() : look;
			case FLOWER -> mixed(x, y, z) % 2 == 0 ? Blocks.AZALEA.defaultBlockState() : look;
			case RAIL, BARS, POST -> {
				for (int way = 0; way < 4; way++) {
					Stuff beside = plan.at(x + HoldPlan.DX[way], y, z + HoldPlan.DZ[way]);
					look = look.setValue(SIDES[way], beside == stuff || stuff != Stuff.POST && SOLID.contains(beside));
				}
				yield look;
			}
			case DRAWERS, FURNACE, SMOKER -> look.setValue(BlockStateProperties.HORIZONTAL_FACING, WAYS[clear(plan, x, y, z)]);
			default -> look;
		};
	}

	/** Which way there's room in front of (x, y, z). */
	private static int clear(HoldPlan plan, int x, int y, int z) {
		for (int way = 0; way < 4; way++) {
			if (plan.at(x + HoldPlan.DX[way], y, z + HoldPlan.DZ[way]) == Stuff.AIR) {
				return way;
			}
		}
		return 0;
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
			if (cx <= HoldPlan.X && cx + 15 >= -HoldPlan.X && cz <= HoldPlan.Z && cz + 15 >= -HoldPlan.Z) {
				HoldPlan plan = plan();
				for (int up = HoldPlan.LOW; up <= HoldPlan.HIGH; up++) {
					int y = up + BASE;
					for (int i = 0; i < 256; i++) {
						int x = cx + (i & 15), z = cz + (i >> 4);
						Stuff stuff = plan.at(x, up, z);
						if (stuff == Stuff.AIR) {
							continue;
						}
						BlockState state = state(plan, x, up, z);
						sections[y - low >> 4].setBlockState(x & 15, y & 15, z & 15, state, false);
						// (drawers do without until somebody opens one: there are very many of them)
						if (state.hasBlockEntity() && stuff != Stuff.DRAWERS) {
							CompoundTag tag = new CompoundTag();
							tag.putString("id", "DUMMY");
							tag.putInt("x", x);
							tag.putInt("y", y);
							tag.putInt("z", z);
							chunk.setBlockEntityNbt(tag);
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
		return -32;
	}

	@Override
	public int getGenDepth() {
		return 384;
	}

	@Override
	public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor heights, RandomState randomState) {
		return heights.getMinY();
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
