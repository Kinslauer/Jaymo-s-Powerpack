package com.jaymostinkering;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BonemealSource;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.world.block.DirtType;
import slimeknights.tconstruct.world.TinkerStructures;
import slimeknights.tconstruct.world.TinkerWorld;
import slimeknights.tconstruct.world.block.FoliageType;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import static com.jaymostinkering.SmelteryTests.check;

/** Slime islands, their trees, geodes, ore and slimes, and that islands keep to themselves */
public final class SlimeIslandTests {
  /** Room above the test for one tree or geode, above everything the other tests build */
  private static final int STOREY = 40;

  private static <T> T find(GameTestHelper helper, ResourceKey<T> key) {
    return helper.getLevel().registryAccess().lookupOrThrow(key.registryKey()).getOrThrow(key).value();
  }

  /** Counts blocks around a position */
  private static int count(ServerLevel level, BlockPos centre, int radius, int height, Predicate<BlockState> test) {
    int found = 0;
    for (BlockPos pos : BlockPos.betweenClosed(centre.offset(-radius, 0, -radius), centre.offset(radius, height, radius))) {
      if (test.test(level.getBlockState(pos))) {
        found++;
      }
    }
    return found;
  }

  /** Every slimy sapling, fungus and propagule becomes a tree of its own wood and leaves */
  @GameTest(maxTicks = 100)
  public void slimeSaplingsGrow(GameTestHelper helper) {
    ServerLevel level = helper.getLevel();
    for (FoliageType type : FoliageType.values()) {
      BlockPos soil = helper.absolutePos(new BlockPos(3, STOREY * (1 + type.ordinal()), 3));
      for (BlockPos pos : BlockPos.betweenClosed(soil.offset(-2, 0, -2), soil.offset(2, 0, 2))) {
        level.setBlock(pos, TinkerWorld.slimeDirt.get(DirtType.EARTH).defaultBlockState(), 2);
      }
      level.setBlock(soil, grassFor(type).defaultBlockState(), 2);
      BlockPos sapling = soil.above();
      Block block = TinkerWorld.slimeSapling.get(type);
      level.setBlock(sapling, block.defaultBlockState(), 2);
      check(helper, block.defaultBlockState().canSurvive(level, sapling), type + " sapling stands on slimy soil");
      RandomSource random = RandomSource.create(17);
      for (int i = 0; i < 40 && level.getBlockState(sapling).is(block); i++) {
        ((BonemealableBlock) block).performBonemeal(level, random, sapling, level.getBlockState(sapling), BonemealSource.INTERACTION);
      }
      Block leaves = TinkerWorld.slimeLeaves.get(type);
      int leafCount = count(level, sapling, 9, 30, state -> state.is(leaves));
      int logs = count(level, sapling, 9, 30, state -> state.is(TinkerTags.BlockItems.SLIMY_LOGS.block()));
      check(helper, leafCount > 10, type + " tree has leaves: " + leafCount);
      check(helper, logs >= 3, type + " tree has logs: " + logs);
    }
    helper.succeed();
  }

  private static Block grassFor(FoliageType type) {
    return switch (type) {
      case EARTH -> TinkerWorld.earthSlimeGrass.get(type);
      case SKY -> TinkerWorld.skySlimeGrass.get(type);
      case ENDER -> TinkerWorld.enderSlimeGrass.get(type);
      case ICHOR, BLOOD -> TinkerWorld.ichorSlimeGrass.get(type);
    };
  }

  /** Every island can be built, from each of its five shapes in time, and is made of what it should be */
  @GameTest(maxTicks = 400)
  public void everyIslandIsBuilt(GameTestHelper helper) {
    ServerLevel level = helper.getLevel();
    island(helper, level, TinkerStructures.earthSlimeIsland, 1, TinkerTags.BlockItems.SLIMY_GRASS.block(), TinkerTags.BlockItems.SLIMY_LOGS.block());
    island(helper, level, TinkerStructures.skySlimeIsland, 2, TinkerTags.BlockItems.SLIMY_GRASS.block(), TinkerTags.BlockItems.SLIMY_LOGS.block());
    island(helper, level, TinkerStructures.oceanSkyslimeIsland, 3, TinkerTags.BlockItems.SLIMY_GRASS.block(), TinkerTags.BlockItems.SLIMY_LOGS.block());
    island(helper, level, TinkerStructures.clayIsland, 4, BlockTags.DIRT, BlockTags.LOGS);
    island(helper, level, TinkerStructures.bloodIsland, 5, TinkerTags.BlockItems.SLIMY_NYLIUM.block(), TinkerTags.BlockItems.SLIMY_LOGS.block());
    island(helper, level, TinkerStructures.endSlimeIsland, 6, TinkerTags.BlockItems.SLIMY_GRASS.block(), TinkerTags.BlockItems.SLIMY_LOGS.block());
    helper.succeed();
  }

  /** Builds an island several times over, out of the way of the tests, and looks at what it is made of */
  private static void island(GameTestHelper helper, ServerLevel level, ResourceKey<Structure> key, int row, TagKey<Block> ground, TagKey<Block> logs) {
    Holder.Reference<Structure> island = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(key);
    ChunkGenerator generator = level.getChunkSource().getGenerator();
    RandomState randomState = level.getChunkSource().randomState();
    int solid = 0, grounds = 0, wood = 0;
    int built = 0;
    // the test world has villages, so some spots are refused
    for (int i = 0; i < 40 && built < 6; i++) {
      ChunkPos chunk = new ChunkPos(600 + row * 6, 600 + i * 6);
      StructureStart start = island.value().generate(island, level.dimension(), level.registryAccess(), generator, generator.getBiomeSource(),
        randomState.createClimateSampler(SamplerContext.EMPTY_UNCACHED), randomState, level.getStructureTemplateManager(), 40 + i, chunk, 0, level, b -> true);
      if (!start.isValid()) {
        continue;
      }
      built++;
      BoundingBox box = start.getBoundingBox();
      // trees reach past the island's own box
      ChunkPos.rangeClosed(new ChunkPos((box.minX() >> 4) - 1, (box.minZ() >> 4) - 1), new ChunkPos((box.maxX() >> 4) + 1, (box.maxZ() >> 4) + 1)).forEach(c -> level.getChunk(c.x(), c.z()));
      ChunkPos.rangeClosed(new ChunkPos(box.minX() >> 4, box.minZ() >> 4), new ChunkPos(box.maxX() >> 4, box.maxZ() >> 4)).forEach(c ->
        start.placeInChunk(level, level.structureManager(), generator, level.getRandom(), new BoundingBox(c.getMinBlockX(), level.getMinY(), c.getMinBlockZ(), c.getMaxBlockX(), level.getMaxY() + 1, c.getMaxBlockZ()), c));
      int here = 0;
      for (BlockPos pos : BlockPos.betweenClosed(box.minX() - 6, box.minY(), box.minZ() - 6, box.maxX() + 6, box.maxY() + 25, box.maxZ() + 6)) {
        BlockState state = level.getBlockState(pos);
        if (!state.isAir() && !(state.getBlock() instanceof LiquidBlock)) {
          here++;
          if (state.is(ground)) {
            grounds++;
          } else if (state.is(logs)) {
            wood++;
          }
        }
        check(helper, !state.is(Blocks.STRUCTURE_BLOCK) && !state.is(Blocks.JIGSAW), key.identifier() + " leaves no markers behind");
      }
      check(helper, here > 20, key.identifier() + " is more than air: " + here + " blocks");
      solid += here;
    }
    check(helper, built == 6, key.identifier() + " found room: " + built);
    check(helper, grounds > 30, key.identifier() + " has its own ground: " + grounds + " of " + solid);
    check(helper, wood > 5, key.identifier() + " has trees: " + wood + " logs");
  }

  /** Geodes and ore place, with crystals that go on growing in the geodes */
  @GameTest(maxTicks = 200)
  public void geodesAndOrePlace(GameTestHelper helper) {
    ServerLevel level = helper.getLevel();
    geode(helper, level, 0, TinkerWorld.earthGeode.getBudding(), "earth_geode");
    geode(helper, level, 1, TinkerWorld.skyGeode.getBudding(), "sky_geode");
    geode(helper, level, 2, TinkerWorld.ichorGeode.getBudding(), "ichor_geode");
    geode(helper, level, 3, TinkerWorld.enderGeode.getBudding(), "ender_geode");
    // the ore is laid in netherrack
    BlockPos centre = helper.absolutePos(new BlockPos(3, STOREY * 5, 3));
    fill(level, centre, 5, Blocks.NETHERRACK);
    Feature ore = feature(level, "cobalt_ore_large");
    for (int i = 0; i < 10; i++) {
      ore.place(level, level.getChunkSource().getGenerator(), RandomSource.create(i), centre);
    }
    int found = count(level, centre.below(5), 5, 10, state -> state.is(TinkerWorld.cobaltOre.get()));
    check(helper, found > 0, "cobalt ore in netherrack: " + found);
    helper.succeed();
  }

  private static Feature feature(ServerLevel level, String name) {
    return level.registryAccess().lookupOrThrow(Registries.FEATURE).getOrThrow(ResourceKey.create(Registries.FEATURE, Identifier.fromNamespaceAndPath("tconstruct", name))).value();
  }

  private static void fill(ServerLevel level, BlockPos centre, int radius, Block block) {
    for (BlockPos pos : BlockPos.betweenClosed(centre.offset(-radius, -radius, -radius), centre.offset(radius, radius, radius))) {
      level.setBlock(pos, block.defaultBlockState(), 2);
    }
  }

  private static void geode(GameTestHelper helper, ServerLevel level, int index, Block budding, String name) {
    BlockPos centre = helper.absolutePos(new BlockPos(3, STOREY * (1 + index), 3));
    fill(level, centre, 14, Blocks.STONE);
    boolean placed = feature(level, name).place(level, level.getChunkSource().getGenerator(), RandomSource.create(3), centre);
    int buds = count(level, centre.below(14), 14, 28, state -> state.is(budding));
    check(helper, placed && buds > 0, name + " has budding crystal: " + buds);
  }

  /** Ore, geodes and slimes reached the biomes they belong in, and stayed out of the others */
  @GameTest(maxTicks = 20)
  public void biomesGainOreGeodesAndSlimes(GameTestHelper helper) {
    RegistryAccess access = helper.getLevel().registryAccess();
    checkBiome(helper, access, Biomes.NETHER_WASTES, List.of(TinkerWorld.placedSmallCobaltOre, TinkerWorld.placedLargeCobaltOre, TinkerWorld.placedIchorGeode), List.of(TinkerWorld.placedEarthGeode));
    checkBiome(helper, access, Biomes.PLAINS, List.of(TinkerWorld.placedEarthGeode, TinkerWorld.placedSkyGeode), List.of(TinkerWorld.placedSmallCobaltOre));
    checkBiome(helper, access, Biomes.OCEAN, List.of(TinkerWorld.placedEarthGeode), List.of(TinkerWorld.placedSkyGeode));
    checkBiome(helper, access, Biomes.END_HIGHLANDS, List.of(TinkerWorld.placedEnderGeode), List.of());
    checkBiome(helper, access, Biomes.THE_END, List.of(), List.of(TinkerWorld.placedEnderGeode));
    checkSpawns(helper, access, Biomes.PLAINS, TinkerWorld.skySlimeEntity.get(), true);
    checkSpawns(helper, access, Biomes.PLAINS, TinkerWorld.terracubeEntity.get(), true);
    checkSpawns(helper, access, Biomes.MUSHROOM_FIELDS, TinkerWorld.terracubeEntity.get(), false);
    checkSpawns(helper, access, Biomes.END_HIGHLANDS, TinkerWorld.enderSlimeEntity.get(), true);
    checkSpawns(helper, access, Biomes.NETHER_WASTES, TinkerWorld.skySlimeEntity.get(), false);
    helper.succeed();
  }

  private static void checkBiome(GameTestHelper helper, RegistryAccess access, ResourceKey<Biome> biome, List<ResourceKey<PlacedFeature>> has, List<ResourceKey<PlacedFeature>> not) {
    List<ResourceKey<PlacedFeature>> features = access.lookupOrThrow(Registries.BIOME).getOrThrow(biome).value().getGenerationSettings().features().stream()
      .flatMap(step -> step.stream()).flatMap(holder -> holder.unwrapKey().stream()).toList();
    has.forEach(key -> check(helper, features.contains(key), biome.identifier() + " has " + key.identifier()));
    not.forEach(key -> check(helper, !features.contains(key), biome.identifier() + " lacks " + key.identifier()));
  }

  private static void checkSpawns(GameTestHelper helper, RegistryAccess access, ResourceKey<Biome> biome, EntityType<?> type, boolean expected) {
    boolean spawns = access.lookupOrThrow(Registries.BIOME).getOrThrow(biome).value().getAttributes().applyModifier(EnvironmentAttributes.NATURAL_MOB_SPAWNS, MobSpawnSettings.EMPTY).getMobsToSpawn(MobCategory.MONSTER).unwrap().stream().anyMatch(entry -> entry.value().type() == type);
    check(helper, spawns == expected, type + " among the monsters of " + biome.identifier() + ": " + spawns);
  }

  /** Slimes come up on their own slimy ground and nowhere else */
  @GameTest(maxTicks = 20)
  public void slimesKeepToSlimyGround(GameTestHelper helper) {
    ServerLevel level = helper.getLevel();
    BlockPos ground = helper.absolutePos(new BlockPos(3, 1, 3));
    checkGround(helper, level, ground, TinkerWorld.skySlimeGrass.get(FoliageType.SKY), TinkerWorld.skySlimeEntity.get(), true);
    checkGround(helper, level, ground, Blocks.GRASS_BLOCK, TinkerWorld.skySlimeEntity.get(), false);
    checkGround(helper, level, ground, TinkerWorld.enderSlimeGrass.get(FoliageType.ENDER), TinkerWorld.enderSlimeEntity.get(), true);
    checkGround(helper, level, ground, Blocks.END_STONE, TinkerWorld.enderSlimeEntity.get(), false);
    helper.succeed();
  }

  private static void checkGround(GameTestHelper helper, ServerLevel level, BlockPos ground, Block block, EntityType<?> type, boolean expected) {
    level.setBlock(ground, block.defaultBlockState(), 2);
    boolean spawns = SpawnPlacements.checkSpawnRules(type, level, EntitySpawnReason.NATURAL, ground.above(), level.getRandom());
    check(helper, spawns == expected, type + " spawns on " + block + ": " + spawns);
  }

  /** In a real Overworld, islands stay away from villages, under the clouds and well above the land */
  @GameTest(maxTicks = 1200)
  public void islandsKeepAwayFromVillagesAndClouds(GameTestHelper helper) {
    ServerLevel level = helper.getLevel();
    RegistryAccess access = level.registryAccess();
    Holder<NoiseGeneratorSettings> settings = access.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD);
    ChunkGenerator generator = new NoiseBasedChunkGenerator(MultiNoiseBiomeSource.createFromPreset(
      access.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD)), settings);
    long seed = 2612;
    RandomState randomState = RandomState.create(access.lookupOrThrow(Registries.NOISE), seed, settings.value());
    ChunkGeneratorStructureState state = generator.createState(access.lookupOrThrow(Registries.STRUCTURE_SET), randomState, seed);

    int reach = 400;
    List<ChunkPos> villages = new ArrayList<>();
    List<ChunkPos> islands = new ArrayList<>();
    int spots = 0, crowded = 0;
    for (Holder<StructureSet> set : state.possibleStructureSets()) {
      boolean village = set.is(Identifier.withDefaultNamespace("villages"));
      if (village) {
        candidates(state, set.value(), reach, chunk -> {
          for (var entry : set.value().structures()) {
            if (stub(level, generator, randomState, seed, chunk, entry.structure().value()) != null) {
              villages.add(chunk);
              return;
            }
          }
        });
      }
    }
    check(helper, villages.size() > 50, "the land has villages: " + villages.size());
    Holder<StructureSet> sky = access.lookupOrThrow(Registries.STRUCTURE_SET).getOrThrow(TinkerStructures.overworldSkyIsland);
    List<ChunkPos> skySpots = new ArrayList<>();
    candidates(state, sky.value(), reach, skySpots::add);
    for (ChunkPos chunk : skySpots) {
      spots++;
      boolean nearVillage = villages.stream().anyMatch(v -> Math.max(Math.abs(v.x() - chunk.x()), Math.abs(v.z() - chunk.z())) <= 12);
      if (nearVillage) {
        crowded++;
      }
      Structure.GenerationStub stub = stub(level, generator, randomState, seed, chunk, find(helper, TinkerStructures.skySlimeIsland));
      if (stub != null) {
        islands.add(chunk);
        check(helper, !nearVillage, "island at " + chunk + " is clear of villages");
        BoundingBox box = stub.getPiecesBuilder().build().calculateBoundingBox();
        int land = generator.getFirstOccupiedHeight(chunk.getMiddleBlockX(), chunk.getMiddleBlockZ(), Heightmap.Types.WORLD_SURFACE_WG, level, randomState);
        // the tallest island and its trees take twenty blocks, and the clouds hang at 192
        check(helper, box.minY() <= 165 && box.maxY() < 185, "island at " + chunk + " is under the clouds: " + box);
        check(helper, box.minY() - land >= 40, "island at " + chunk + " hangs well above the land: " + box.minY() + " over " + land);
      }
    }
    check(helper, crowded > 0, "some spots are near a village, or this proves nothing");
    check(helper, islands.size() > 5, "islands still turn up: " + islands.size() + " of " + spots + " spots");
    org.slf4j.LoggerFactory.getLogger("SlimeIslandTests").info("{} sky islands at {} spots in {}x{} chunks; {} spots near one of {} villages", islands.size(), spots, reach * 2, reach * 2, crowded, villages.size());
    helper.succeed();
  }

  /** Calls the action for each chunk the set may use */
  private static void candidates(ChunkGeneratorStructureState state, StructureSet set, int reach, java.util.function.Consumer<ChunkPos> action) {
    for (int x = -reach; x < reach; x++) {
      for (int z = -reach; z < reach; z++) {
        if (set.placement().isStructureChunk(state, x, z)) {
          action.accept(new ChunkPos(x, z));
        }
      }
    }
  }

  private static Structure.GenerationStub stub(ServerLevel level, ChunkGenerator generator, RandomState randomState, long seed, ChunkPos chunk, Structure structure) {
    return structure.findValidGenerationPoint(new Structure.GenerationContext(level.registryAccess(), generator, generator.getBiomeSource(),
      randomState.createClimateSampler(SamplerContext.EMPTY_UNCACHED), randomState, level.getStructureTemplateManager(), seed, chunk, level, structure.biomes()::contains)).orElse(null);
  }
}
