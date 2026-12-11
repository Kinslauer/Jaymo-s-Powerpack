package com.jaymoskingdoms.seas;

import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.serialization.MapCodec;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.GrowingPlantHeadBlock;
import net.minecraft.world.level.block.SeaPickleBlock;
import net.minecraft.world.level.block.TallSeagrassBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;

/**
 * A living sea floor (Andy's "Fill the oceans with life" picks, 2026-12-11, after a clip of a bare kelp floor and a
 * picture of a crowded reef). One feature ({@code jaymoskingdoms:sea_floor}) runs once in every chunk that has sea in it
 * and dresses each column of sea bed by the sea above it, from vanilla blocks only:
 * <ul>
 * <li><b>Reefs</b> in the warm and lukewarm seas: thick beds of coral blocks, coral plants, fans and the game's own coral
 * trees, claws and mounds, broken by gaps of sand (his pick "thick reef beds with sand gaps"), their colours in drifts
 * rather than speckle, sea pickles glowing among them and now and then a sponge. The temperate sea has reef
 * <b>patches</b> ({@link #PATCH_FROM}); the cold and frozen seas none.</li>
 * <li><b>The temperate and cold seas</b> (his pick "tall kelp forests, rock spires and arches, glowing sea pickles"):
 * kelp forests whose hearts reach the surface, seagrass meadows between them, a floor of sand broken by gravel and clay,
 * boulders crowned with sea pickles, now and then old bone, and every few chunks a rock spire or an arch of stone
 * ({@link #SPIRE_ONE_IN}, {@link #ARCH_ONE_IN}). The frozen seas get the floor, spires and arches, no kelp.</li>
 * </ul>
 * Only natural ground is dressed: a column whose bed isn't sand, gravel, clay, mud, dirt or stone (a ruin's floor, a
 * wreck's deck) is left alone, and a spire or arch is only raised where its whole footing is. Nothing comes within
 * {@link #CLEAR_TOP} of the surface but kelp, so boats never ground on it. New chunks only (his pick).
 */
public final class SeaFloor {
	// ---- tuning ----
	/** The least water over the bed (blocks) for anything to grow, and how far under the surface spires and coral stop. */
	static final int MIN_DEPTH = 3, CLEAR_TOP = 3;
	/** Reef noise above this is reef: the warm and lukewarm seas (thick, about three fifths of the bed), the temperate sea's patches. */
	static final float REEF_FROM = -0.2F, PATCH_FROM = 0.5F;
	/** In a reef column: the bed turned to coral block, a coral tree/claw/mound on it, a plant or fan, sea pickles, a sponge. */
	static final float CORAL_BED = 0.65F, CORAL_TREE = 0.06F, CORAL_PLANT = 0.5F, REEF_PICKLES = 0.035F, SPONGE = 0.004F;
	/** Seagrass between reefs, in the meadows of the cooler seas, and elsewhere. */
	static final float REEF_GAP_GRASS = 0.3F, MEADOW_GRASS = 0.55F, STRAY_GRASS = 0.08F, TALL_GRASS = 0.35F;
	/** Kelp forest noise above this is forest, above the second its heart (kelp to the surface); the share of a forest's columns grown. */
	static final float FOREST_FROM = 0.1F, HEART_FROM = 0.45F, FOREST_KELP = 0.6F, STRAY_KELP = 0.03F;
	/** Floor patches: gravel below, clay above. */
	static final float GRAVEL_BELOW = -0.5F, CLAY_ABOVE = 0.6F;
	/** Boulders with sea pickles, and old bone, per column. */
	static final float BOULDER = 0.006F, BONE = 0.0015F;
	/** One chunk in this many of cooler sea gets a spire, and one in this many an arch; the depth each needs. */
	static final int SPIRE_ONE_IN = 5, ARCH_ONE_IN = 12, SPIRE_DEPTH = 10, ARCH_DEPTH = 14;

	private static final ResourceKey<Feature> CORALS = ResourceKey.create(Registries.FEATURE, Identifier.withDefaultNamespace("warm_ocean_vegetation"));
	private static final List<Block> CORAL_BLOCKS = List.of(Blocks.TUBE_CORAL_BLOCK, Blocks.BRAIN_CORAL_BLOCK, Blocks.BUBBLE_CORAL_BLOCK, Blocks.FIRE_CORAL_BLOCK,
		Blocks.HORN_CORAL_BLOCK);
	private static final List<Block> CORAL_PLANTS = List.of(Blocks.TUBE_CORAL, Blocks.BRAIN_CORAL, Blocks.BUBBLE_CORAL, Blocks.FIRE_CORAL, Blocks.HORN_CORAL);
	private static final List<Block> CORAL_FANS = List.of(Blocks.TUBE_CORAL_FAN, Blocks.BRAIN_CORAL_FAN, Blocks.BUBBLE_CORAL_FAN, Blocks.FIRE_CORAL_FAN,
		Blocks.HORN_CORAL_FAN);
	private static final List<Block> ROCK = List.of(Blocks.STONE, Blocks.ANDESITE, Blocks.TUFF, Blocks.COBBLESTONE, Blocks.STONE, Blocks.ANDESITE);
	private static final Map<Long, Noises> NOISES = new ConcurrentHashMap<>();

	private SeaFloor() {
	}

	/** The sea's kinds, by what dresses its bed. */
	enum Sea {
		WARM, TEMPERATE, COLD, FROZEN, NONE
	}

	private record Noises(SimplexNoise reef, SimplexNoise detail, SimplexNoise colour, SimplexNoise forest, SimplexNoise floor) {
		static Noises of(long seed) {
			RandomSource random = new LegacyRandomSource(seed ^ 0x5EAF100DL);
			return new Noises(new SimplexNoise(random), new SimplexNoise(random), new SimplexNoise(random), new SimplexNoise(random), new SimplexNoise(random));
		}
	}

	public static void register() {
		Registry.register(BuiltInRegistries.FEATURE_TYPE, JaymosKingdoms.id("sea_floor"), Dress.CODEC);
		BiomeModifications.addFeature(BiomeSelectors.tag(BiomeTags.IS_OCEAN), GenerationStep.Decoration.VEGETAL_DECORATION,
			ResourceKey.create(Registries.PLACED_FEATURE, JaymosKingdoms.id("sea_floor")));
	}

	static Sea sea(Holder<Biome> biome) {
		if (biome.is(Biomes.WARM_OCEAN) || biome.is(Biomes.LUKEWARM_OCEAN) || biome.is(Biomes.DEEP_LUKEWARM_OCEAN)) {
			return Sea.WARM;
		}
		if (biome.is(Biomes.OCEAN) || biome.is(Biomes.DEEP_OCEAN)) {
			return Sea.TEMPERATE;
		}
		if (biome.is(Biomes.COLD_OCEAN) || biome.is(Biomes.DEEP_COLD_OCEAN)) {
			return Sea.COLD;
		}
		if (biome.is(Biomes.FROZEN_OCEAN) || biome.is(Biomes.DEEP_FROZEN_OCEAN)) {
			return Sea.FROZEN;
		}
		return Sea.NONE;
	}

	/** Ground the sea laid down, which may be dressed: not a building's floor or a wreck's deck. */
	static boolean natural(BlockState state) {
		return state.is(BlockTags.SAND) || state.is(Blocks.GRAVEL) || state.is(Blocks.CLAY) || state.is(Blocks.MUD) || state.is(BlockTags.DIRT)
			|| state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(Blocks.MAGMA_BLOCK);
	}

	static boolean water(WorldGenLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.is(Blocks.WATER) && state.getFluidState().isSource();
	}

	static BlockState wet(BlockState state) {
		return state.hasProperty(BlockStateProperties.WATERLOGGED) ? state.setValue(BlockStateProperties.WATERLOGGED, true) : state;
	}

	/** The feature itself: dresses the chunk's whole bed, column by column. */
	public record Dress() implements Feature {
		public static final MapCodec<Dress> CODEC = MapCodec.unit(Dress::new);

		@Override
		public MapCodec<Dress> codec() {
			return CODEC;
		}

		@Override
		public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
			int x0 = origin.getX() & ~15, z0 = origin.getZ() & ~15;
			int seaLevel = level.getSeaLevel();
			Noises noise = NOISES.computeIfAbsent(level.getSeed(), Noises::of);
			Holder<Feature> corals = level.registryAccess().lookupOrThrow(Registries.FEATURE).get(CORALS).orElse(null);
			BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
			boolean any = false;
			Sea chunkSea = Sea.NONE;
			int deepest = 0;
			for (int dx = 0; dx < 16; dx++) {
				for (int dz = 0; dz < 16; dz++) {
					int x = x0 + dx, z = z0 + dz;
					int y = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
					int depth = seaLevel - y;
					if (depth < MIN_DEPTH || !water(level, at.set(x, y, z)) || !natural(level.getBlockState(at.set(x, y - 1, z)))) {
						continue;
					}
					Sea sea = sea(level.getBiome(at.set(x, y, z)));
					if (sea == Sea.NONE) {
						continue;
					}
					if (depth > deepest) {
						deepest = depth;
						chunkSea = sea;
					}
					any |= column(level, generator, random, noise, corals, sea, x, y, z, depth);
				}
			}
			// a spire or an arch in the cooler seas, every few chunks
			if (chunkSea != Sea.NONE && chunkSea != Sea.WARM) {
				if (deepest >= ARCH_DEPTH && random.nextInt(ARCH_ONE_IN) == 0) {
					any |= arch(level, random, x0 + 8, z0 + 8, seaLevel);
				} else if (deepest >= SPIRE_DEPTH && random.nextInt(SPIRE_ONE_IN) == 0) {
					any |= spire(level, random, x0 + 2 + random.nextInt(12), z0 + 2 + random.nextInt(12), seaLevel);
				}
			}
			return any;
		}
	}

	/** Dresses one column of bed, {@code y} being the first water above it. */
	private static boolean column(WorldGenLevel level, ChunkGenerator generator, RandomSource random, Noises noise, Holder<Feature> corals, Sea sea,
		int x, int y, int z, int depth) {
		BlockPos bed = new BlockPos(x, y - 1, z), on = new BlockPos(x, y, z);
		float reef = noise.reef().get(x / 28.0, z / 28.0) + 0.35F * noise.detail().get(x / 9.0, z / 9.0);
		boolean isReef = sea == Sea.WARM && reef > REEF_FROM || sea == Sea.TEMPERATE && reef > PATCH_FROM;
		if (isReef && depth >= MIN_DEPTH + 1) {
			// colours lie in drifts: the drift's own coral, now and then another
			int drift = Math.floorMod((int)Math.floor((noise.colour().get(x / 20.0, z / 20.0) + 1.0F) * 2.5F), CORAL_BLOCKS.size());
			int kind = random.nextFloat() < 0.25F ? random.nextInt(CORAL_BLOCKS.size()) : drift;
			if (random.nextFloat() < SPONGE) {
				level.setBlock(bed, Blocks.WET_SPONGE.defaultBlockState(), Block.UPDATE_CLIENTS);
				return true;
			}
			boolean coralBed = random.nextFloat() < CORAL_BED;
			if (coralBed) {
				level.setBlock(bed, CORAL_BLOCKS.get(kind).defaultBlockState(), Block.UPDATE_CLIENTS);
			}
			float roll = random.nextFloat();
			if (roll < CORAL_TREE && corals != null && depth >= MIN_DEPTH + CLEAR_TOP + 3) {
				corals.value().place(level, generator, random, on);
			} else if (roll < CORAL_TREE + CORAL_PLANT) {
				List<Block> set = random.nextBoolean() ? CORAL_PLANTS : CORAL_FANS;
				level.setBlock(on, wet(set.get(kind).defaultBlockState()), Block.UPDATE_CLIENTS);
			} else if (roll < CORAL_TREE + CORAL_PLANT + REEF_PICKLES && coralBed) {
				pickles(level, random, on);
			} else if (!coralBed && random.nextFloat() < REEF_GAP_GRASS) {
				seagrass(level, random, on, depth);
			}
			return true;
		}
		if (sea == Sea.WARM) {
			if (random.nextFloat() < REEF_GAP_GRASS) {
				seagrass(level, random, on, depth);
			}
			return true;
		}
		// the cooler seas: the floor first
		float floor = noise.floor().get(x / 16.0, z / 16.0);
		if (level.getBlockState(bed).is(BlockTags.SAND)) {
			if (floor < GRAVEL_BELOW) {
				level.setBlock(bed, Blocks.GRAVEL.defaultBlockState(), Block.UPDATE_CLIENTS);
			} else if (floor > CLAY_ABOVE) {
				level.setBlock(bed, Blocks.CLAY.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}
		if (random.nextFloat() < BOULDER) {
			boulder(level, random, bed.above());
			return true;
		}
		if (random.nextFloat() < BONE) {
			level.setBlock(on, Blocks.BONE_BLOCK.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.getRandom(random)), Block.UPDATE_CLIENTS);
			return true;
		}
		if (sea == Sea.FROZEN) {
			return true;
		}
		float forest = noise.forest().get(x / 40.0, z / 40.0) + 0.25F * noise.detail().get(x / 7.0, z / 7.0);
		if (forest > FOREST_FROM && random.nextFloat() < FOREST_KELP) {
			boolean heart = forest > HEART_FROM;
			int most = depth - 1;
			int height = heart ? Math.max(1, most - random.nextInt(3)) : 2 + random.nextInt(Math.max(1, most / 2));
			kelp(level, random, on, Math.min(height, most));
		} else if (forest > FOREST_FROM - 0.35F && random.nextFloat() < MEADOW_GRASS) {
			seagrass(level, random, on, depth);
		} else if (random.nextFloat() < STRAY_KELP) {
			kelp(level, random, on, Math.min(depth - 1, 3 + random.nextInt(6)));
		} else if (random.nextFloat() < STRAY_GRASS) {
			seagrass(level, random, on, depth);
		}
		return true;
	}

	private static void seagrass(WorldGenLevel level, RandomSource random, BlockPos at, int depth) {
		if (depth >= 3 && random.nextFloat() < TALL_GRASS && water(level, at.above())) {
			level.setBlock(at, Blocks.TALL_SEAGRASS.defaultBlockState().setValue(TallSeagrassBlock.HALF, DoubleBlockHalf.LOWER), Block.UPDATE_CLIENTS);
			level.setBlock(at.above(), Blocks.TALL_SEAGRASS.defaultBlockState().setValue(TallSeagrassBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS);
		} else {
			level.setBlock(at, Blocks.SEAGRASS.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
	}

	/** A kelp column {@code height} tall, stopping at anything but water. */
	private static void kelp(WorldGenLevel level, RandomSource random, BlockPos from, int height) {
		BlockPos.MutableBlockPos at = from.mutable();
		int placed = 0;
		for (int i = 0; i < height && water(level, at) && water(level, at.above()); i++) {
			level.setBlock(at, Blocks.KELP_PLANT.defaultBlockState(), Block.UPDATE_CLIENTS);
			at.move(Direction.UP);
			placed++;
		}
		if (placed > 0 || water(level, at)) {
			level.setBlock(at, Blocks.KELP.defaultBlockState().setValue(GrowingPlantHeadBlock.AGE, 20 + random.nextInt(4)), Block.UPDATE_CLIENTS);
		}
	}

	private static void pickles(WorldGenLevel level, RandomSource random, BlockPos at) {
		if (water(level, at)) {
			level.setBlock(at, Blocks.SEA_PICKLE.defaultBlockState().setValue(SeaPickleBlock.PICKLES, 1 + random.nextInt(4)), Block.UPDATE_CLIENTS);
		}
	}

	/** A small mound of stone with sea pickles glowing on it. */
	private static void boulder(WorldGenLevel level, RandomSource random, BlockPos base) {
		int size = 1 + random.nextInt(2);
		for (int dx = 0; dx < size; dx++) {
			for (int dz = 0; dz < size; dz++) {
				BlockPos at = base.offset(dx, 0, dz);
				if (water(level, at)) {
					level.setBlock(at, ROCK.get(random.nextInt(ROCK.size())).defaultBlockState(), Block.UPDATE_CLIENTS);
					if (random.nextFloat() < 0.6F) {
						pickles(level, random, at.above());
					}
				}
			}
		}
	}

	/** Whether a round footing of {@code radius} round ({@code x}, {@code z}) is all natural bed, its lowest bed's height (or {@code Integer.MIN_VALUE}). */
	private static int footing(WorldGenLevel level, int x, int z, int radius) {
		int lowest = Integer.MAX_VALUE;
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int dx = -radius; dx <= radius; dx++) {
			for (int dz = -radius; dz <= radius; dz++) {
				if (dx * dx + dz * dz > radius * radius + 1) {
					continue;
				}
				int y = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x + dx, z + dz);
				if (!water(level, at.set(x + dx, y, z + dz)) || !natural(level.getBlockState(at.set(x + dx, y - 1, z + dz)))) {
					return Integer.MIN_VALUE;
				}
				lowest = Math.min(lowest, y);
			}
		}
		return lowest;
	}

	/** A tapering spire of rock from the bed, sea pickles on its ledges. */
	private static boolean spire(WorldGenLevel level, RandomSource random, int x, int z, int seaLevel) {
		int radius = 2 + random.nextInt(2);
		int base = footing(level, x, z, radius);
		if (base == Integer.MIN_VALUE) {
			return false;
		}
		int top = Math.min(seaLevel - CLEAR_TOP, base + 8 + random.nextInt(12));
		if (top - base < 6) {
			return false;
		}
		double leanX = (random.nextDouble() - 0.5) * 0.25, leanZ = (random.nextDouble() - 0.5) * 0.25;
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int y = base - 1; y <= top; y++) {
			double t = (double)(y - base) / (top - base);
			double r = radius * (1.0 - t * 0.8) + 0.4;
			double cx = x + leanX * (y - base), cz = z + leanZ * (y - base);
			for (int dx = -radius - 3; dx <= radius + 3; dx++) {
				for (int dz = -radius - 3; dz <= radius + 3; dz++) {
					double ox = x + dx + 0.5 - cx - 0.5, oz = z + dz + 0.5 - cz - 0.5;
					double wobble = 0.35 * random.nextDouble();
					if (ox * ox + oz * oz > (r + wobble) * (r + wobble)) {
						continue;
					}
					at.set(x + dx, y, z + dz);
					BlockState here = level.getBlockState(at);
					if (y < base ? natural(here) || here.is(Blocks.WATER) : water(level, at) || here.is(BlockTags.REPLACEABLE)) {
						level.setBlock(at, ROCK.get(random.nextInt(ROCK.size())).defaultBlockState(), Block.UPDATE_CLIENTS);
					}
				}
			}
		}
		ledges(level, random, x, z, radius + 3, base, top);
		return true;
	}

	/** An arch of rock: two legs from the bed and a curved span between them, well under the surface. */
	private static boolean arch(WorldGenLevel level, RandomSource random, int x, int z, int seaLevel) {
		boolean alongX = random.nextBoolean();
		int half = 3 + random.nextInt(2);
		int ax = alongX ? x - half : x, az = alongX ? z : z - half, bx = alongX ? x + half : x, bz = alongX ? z : z + half;
		int baseA = footing(level, ax, az, 1), baseB = footing(level, bx, bz, 1);
		if (baseA == Integer.MIN_VALUE || baseB == Integer.MIN_VALUE) {
			return false;
		}
		int base = Math.min(baseA, baseB);
		int crown = Math.min(seaLevel - CLEAR_TOP, Math.max(baseA, baseB) + 6 + random.nextInt(4));
		if (crown - base < 6) {
			return false;
		}
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		// the curve: a half ellipse from leg to leg, two blocks thick, three wide
		for (int s = -half - 1; s <= half + 1; s++) {
			double t = Math.max(-1.0, Math.min(1.0, (double)s / half));
			int under = crown - 1 - (int)Math.round((crown - 1 - base) * (1.0 - Math.sqrt(1.0 - t * t)));
			int legBase = Math.abs(s) >= half ? (s < 0 ? baseA : baseB) - 1 : under;
			for (int y = legBase; y <= crown; y++) {
				if (y < under && Math.abs(s) < half) {
					continue;
				}
				for (int w = -1; w <= 1; w++) {
					at.set(alongX ? x + s : x + w, y, alongX ? z + w : z + s);
					if (water(level, at) || y < base + 1 && natural(level.getBlockState(at))) {
						level.setBlock(at, ROCK.get(random.nextInt(ROCK.size())).defaultBlockState(), Block.UPDATE_CLIENTS);
					}
				}
			}
		}
		ledges(level, random, x, z, half + 2, base, crown);
		return true;
	}

	/** Sea pickles on a few of the top faces of what was just raised round ({@code x}, {@code z}). */
	private static void ledges(WorldGenLevel level, RandomSource random, int x, int z, int reach, int base, int top) {
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int i = 0; i < 10; i++) {
			int px = x + random.nextInt(reach * 2 + 1) - reach, pz = z + random.nextInt(reach * 2 + 1) - reach;
			for (int y = top + 1; y > base; y--) {
				at.set(px, y, pz);
				if (water(level, at) && ROCK.contains(level.getBlockState(at.below()).getBlock())) {
					pickles(level, random, at.immutable());
					break;
				}
			}
		}
	}
}
