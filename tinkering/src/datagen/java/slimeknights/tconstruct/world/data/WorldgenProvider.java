package slimeknights.tconstruct.world.data;

import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.data.worldgen.BlockStateProviders;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.levelgen.feature.GeodeFeature;
import net.minecraft.world.level.levelgen.feature.OreFeature;
import net.minecraft.world.level.levelgen.feature.TreeFeature;
import net.minecraft.world.level.levelgen.structure.placement.AbstractSpreadingStructurePlacement.FrequencyReductionMethod;
import slimeknights.tconstruct.world.TinkerStructures;
import slimeknights.tconstruct.world.worldgen.islands.Solitude;
import slimeknights.tconstruct.world.worldgen.trees.feature.SlimeFungusFeature;
import slimeknights.tconstruct.world.worldgen.trees.feature.SlimeTreeFeature;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistrySetBuilder;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.BootstrapContext;
import net.minecraft.data.worldgen.features.TreeFeatures;
import net.minecraft.data.worldgen.placement.PlacementUtils;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.valueproviders.ConstantInt;
import net.minecraft.util.valueproviders.IntProvider;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.MangrovePropaguleBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.GenerationStep.Decoration;
import net.minecraft.world.level.levelgen.GeodeBlockSettings;
import net.minecraft.world.level.levelgen.GeodeCrackSettings;
import net.minecraft.world.level.levelgen.GeodeLayerSettings;
import net.minecraft.world.level.levelgen.VerticalAnchor;
import net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.featuresize.TwoLayersFeatureSize;
import net.minecraft.world.level.levelgen.feature.foliageplacers.RandomSpreadFoliagePlacer;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;
import net.minecraft.world.level.levelgen.feature.stateproviders.RandomizedIntStateProvider;
import net.minecraft.world.level.levelgen.feature.treedecorators.AttachedToLeavesDecorator;
import net.minecraft.world.level.levelgen.feature.trunkplacers.UpwardsBranchingTrunkPlacer;
import net.minecraft.world.level.levelgen.placement.BiomeFilter;
import net.minecraft.world.level.levelgen.placement.CountPlacement;
import net.minecraft.world.level.levelgen.placement.HeightRangePlacement;
import net.minecraft.world.level.levelgen.placement.InSquarePlacement;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;
import net.minecraft.world.level.levelgen.placement.RarityFilter;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.Structure.StructureSettings;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureSet.StructureSelectionEntry;
import net.minecraft.world.level.levelgen.structure.StructureSpawnOverride;
import net.minecraft.world.level.levelgen.structure.StructureSpawnOverride.BoundingBoxType;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockMatchTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.RuleTest;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.common.registration.object.GeodeItemObject;
import slimeknights.tconstruct.common.registration.object.GeodeItemObject.BudSize;
import slimeknights.tconstruct.shared.block.SlimeType;
import slimeknights.tconstruct.world.TinkerWorld;
import slimeknights.tconstruct.world.block.FoliageType;
import slimeknights.tconstruct.world.block.SlimeVineBlock;
import slimeknights.tconstruct.world.block.SlimeVineBlock.VineStage;
import slimeknights.tconstruct.world.worldgen.islands.IslandStructure;
import slimeknights.tconstruct.world.worldgen.trees.ExtraRootVariantPlacer;
import slimeknights.tconstruct.world.worldgen.trees.LeaveVineDecorator;
import slimeknights.tconstruct.world.worldgen.trees.config.SlimeFungusConfig;
import slimeknights.tconstruct.world.worldgen.trees.config.SlimeTreeConfig;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static net.minecraft.core.HolderSet.direct;
import static slimeknights.tconstruct.TConstruct.getResource;
import static slimeknights.tconstruct.world.TinkerStructures.bloodIsland;
import static slimeknights.tconstruct.world.TinkerStructures.bloodSlimeFungus;
import static slimeknights.tconstruct.world.TinkerStructures.bloodSlimeIslandFungus;
import static slimeknights.tconstruct.world.TinkerStructures.clayIsland;
import static slimeknights.tconstruct.world.TinkerStructures.earthSlimeIsland;
import static slimeknights.tconstruct.world.TinkerStructures.earthSlimeIslandTree;
import static slimeknights.tconstruct.world.TinkerStructures.earthSlimeTree;
import static slimeknights.tconstruct.world.TinkerStructures.endSkyIsland;
import static slimeknights.tconstruct.world.TinkerStructures.endSlimeIsland;
import static slimeknights.tconstruct.world.TinkerStructures.enderSlimeTree;
import static slimeknights.tconstruct.world.TinkerStructures.enderSlimeTreeTall;
import static slimeknights.tconstruct.world.TinkerStructures.ichorSlimeFungus;
import static slimeknights.tconstruct.world.TinkerStructures.netherOceanIsland;
import static slimeknights.tconstruct.world.TinkerStructures.oceanSkyslimeIsland;
import static slimeknights.tconstruct.world.TinkerStructures.overworldOceanIsland;
import static slimeknights.tconstruct.world.TinkerStructures.overworldSkyIsland;
import static slimeknights.tconstruct.world.TinkerStructures.skySlimeIsland;
import static slimeknights.tconstruct.world.TinkerStructures.skySlimeIslandTree;
import static slimeknights.tconstruct.world.TinkerStructures.skySlimeTree;
import static slimeknights.tconstruct.world.TinkerWorld.configuredEarthGeode;
import static slimeknights.tconstruct.world.TinkerWorld.configuredEnderGeode;
import static slimeknights.tconstruct.world.TinkerWorld.configuredIchorGeode;
import static slimeknights.tconstruct.world.TinkerWorld.configuredLargeCobaltOre;
import static slimeknights.tconstruct.world.TinkerWorld.configuredLargeArditeOre;
import static slimeknights.tconstruct.world.TinkerWorld.configuredSmallArditeOre;
import static slimeknights.tconstruct.world.TinkerWorld.configuredSkyGeode;
import static slimeknights.tconstruct.world.TinkerWorld.configuredSmallCobaltOre;
import static slimeknights.tconstruct.world.TinkerWorld.earthGeode;
import static slimeknights.tconstruct.world.TinkerWorld.enderGeode;
import static slimeknights.tconstruct.world.TinkerWorld.ichorGeode;
import static slimeknights.tconstruct.world.TinkerWorld.placedEarthGeode;
import static slimeknights.tconstruct.world.TinkerWorld.placedEnderGeode;
import static slimeknights.tconstruct.world.TinkerWorld.placedIchorGeode;
import static slimeknights.tconstruct.world.TinkerWorld.placedLargeCobaltOre;
import static slimeknights.tconstruct.world.TinkerWorld.placedLargeArditeOre;
import static slimeknights.tconstruct.world.TinkerWorld.placedSmallArditeOre;
import static slimeknights.tconstruct.world.TinkerWorld.placedSkyGeode;
import static slimeknights.tconstruct.world.TinkerWorld.placedSmallCobaltOre;
import static slimeknights.tconstruct.world.TinkerWorld.skyGeode;

/** Provider for all our worldgen datapack registry stuff */
public class WorldgenProvider {
  /** How far islands stay from settlements, in chunks */
  private static final int SETTLEMENT_CHUNKS = 12;

  private WorldgenProvider() {}

  /** Registers this provider with the data generator */
  public static void register(RegistrySetBuilder builder) {
    builder.add(Registries.FEATURE, WorldgenProvider::registerFeatures);
    builder.add(Registries.PLACED_FEATURE, WorldgenProvider::registerPlacedFeatures);
    builder.add(Registries.STRUCTURE, WorldgenProvider::registerStructures);
    builder.add(Registries.STRUCTURE_SET, WorldgenProvider::registerStructureSets);
  }

  /** Registers all features */
  private static void registerFeatures(BootstrapContext<Feature> context) {
    HolderGetter<Block> blocks = context.lookup(Registries.BLOCK);
    Holder<BlockStateProvider> soil = context.lookup(Registries.BLOCK_STATE_PROVIDER).getOrThrow(BlockStateProviders.SOIL_BENEATH_TREE);
    HolderSet<Block> logsGrowThrough = blocks.getOrThrow(TinkerTags.Blocks.ENDERBARK_LOGS_CAN_GROW_THROUGH);
    HolderSet<Block> rootsGrowThrough = blocks.getOrThrow(TinkerTags.Blocks.ENDERBARK_ROOTS_CAN_GROW_THROUGH);
    // sapling trees
    context.register(earthSlimeTree, new SlimeTreeFeature(
             new SlimeTreeConfig.Builder()
               .planted()
               .trunk(TinkerWorld.greenheart.getLog())
               .leaves(TinkerWorld.slimeLeaves.get(FoliageType.EARTH))
               .baseHeight(4).randomHeight(3)
               .build()));
    context.register(skySlimeTree, new SlimeTreeFeature(
             new SlimeTreeConfig.Builder()
               .planted().canDoubleHeight()
               .trunk(TinkerWorld.skyroot.getLog())
               .leaves(TinkerWorld.slimeLeaves.get(FoliageType.SKY))
               .build()));
    // island trees
    context.register(earthSlimeIslandTree, new SlimeTreeFeature(
             new SlimeTreeConfig.Builder()
               .trunk(TinkerWorld.greenheart.getLog())
               .leaves(TinkerWorld.slimeLeaves.get(FoliageType.EARTH))
               .baseHeight(4).randomHeight(3)
               .build()));
    context.register(skySlimeIslandTree, new SlimeTreeFeature(
             new SlimeTreeConfig.Builder()
               .canDoubleHeight()
               .trunk(TinkerWorld.skyroot.getLog())
               .leaves(TinkerWorld.slimeLeaves.get(FoliageType.SKY))
               .vines(TinkerWorld.skySlimeVine.get().defaultBlockState().setValue(SlimeVineBlock.STAGE, VineStage.MIDDLE))
               .build()));

    // mangrove style
    context.register(enderSlimeTree,
             new TreeFeature.Builder(BlockStateProvider.of(TinkerWorld.enderbark.getLog()),
                                          new UpwardsBranchingTrunkPlacer(2, 1, 4, UniformInt.of(1, 4), 0.5F, UniformInt.of(0, 1), logsGrowThrough),
                                          BlockStateProvider.of(TinkerWorld.slimeLeaves.get(FoliageType.ENDER)),
                                          new RandomSpreadFoliagePlacer(ConstantInt.of(3), ConstantInt.of(0), ConstantInt.of(2), 70),
                                          ExtraRootVariantPlacer.builder()
                                                                .trunkOffset(UniformInt.of(1, 3))
                                                                .rootBlock(TinkerWorld.enderbarkRoots.get())
                                                                .canGrowThrough(rootsGrowThrough)
                                                                .slimyRoots(TinkerWorld.slimyEnderbarkRoots)
                                                                .buildOptional(),
                                          new TwoLayersFeatureSize(2, 0, 2), soil)
               .decorators(List.of(new LeaveVineDecorator(TinkerWorld.enderSlimeVine.get(), 0.125F), new AttachedToLeavesDecorator(0.14F, 1, 0, Holder.direct(new RandomizedIntStateProvider(BlockStateProvider.of(TinkerWorld.slimeSapling.get(FoliageType.ENDER).defaultBlockState().setValue(BlockStateProperties.HANGING, true)), MangrovePropaguleBlock.AGE, UniformInt.of(0, 4))), 2, List.of(Direction.DOWN))))
               .ignoreVines()
               .build());
    context.register(enderSlimeTreeTall,
             new TreeFeature.Builder(BlockStateProvider.of(TinkerWorld.enderbark.getLog()),
                                          new UpwardsBranchingTrunkPlacer(4, 1, 9, UniformInt.of(1, 6), 0.5F, UniformInt.of(0, 1), logsGrowThrough),
                                          BlockStateProvider.of(TinkerWorld.slimeLeaves.get(FoliageType.ENDER)),
                                          new RandomSpreadFoliagePlacer(ConstantInt.of(3), ConstantInt.of(0), ConstantInt.of(2), 70),
                                          ExtraRootVariantPlacer.builder()
                                                                .trunkOffset(UniformInt.of(3, 7))
                                                                .rootBlock(TinkerWorld.enderbarkRoots.get())
                                                                .canGrowThrough(rootsGrowThrough)
                                                                .slimyRoots(TinkerWorld.slimyEnderbarkRoots)
                                                                .buildOptional(),
                                          new TwoLayersFeatureSize(3, 0, 2), soil)
               .decorators(List.of(new LeaveVineDecorator(TinkerWorld.enderSlimeVine.get(), 0.125F), new AttachedToLeavesDecorator(0.14F, 1, 0, Holder.direct(new RandomizedIntStateProvider(BlockStateProvider.of(TinkerWorld.slimeSapling.get(FoliageType.ENDER).defaultBlockState().setValue(BlockStateProperties.HANGING, true)), MangrovePropaguleBlock.AGE, UniformInt.of(0, 4))), 2, List.of(Direction.DOWN))))
               .ignoreVines()
               .build());

    // fungus style
    BlockPredicate slimyFungusGrowThrough = BlockPredicate.matchesTag(TinkerTags.Blocks.SLIMY_FUNGUS_CAN_GROW_THROUGH);
    context.register(bloodSlimeFungus, new SlimeFungusFeature(
             new SlimeFungusConfig(
               TinkerTags.BlockItems.SLIMY_SOIL.block(),
               TinkerWorld.bloodshroom.getLog().defaultBlockState(),
               TinkerWorld.slimeLeaves.get(FoliageType.BLOOD).defaultBlockState(),
               TinkerWorld.congealedSlime.get(SlimeType.ICHOR).defaultBlockState(),
               slimyFungusGrowThrough,
               true)));
    context.register(bloodSlimeIslandFungus, new SlimeFungusFeature(
             new SlimeFungusConfig(
               TinkerTags.BlockItems.SLIMY_NYLIUM.block(),
               TinkerWorld.bloodshroom.getLog().defaultBlockState(),
               TinkerWorld.slimeLeaves.get(FoliageType.BLOOD).defaultBlockState(),
               TinkerWorld.congealedSlime.get(SlimeType.ICHOR).defaultBlockState(),
               slimyFungusGrowThrough,
               false)));
    context.register(ichorSlimeFungus, new SlimeFungusFeature(
             new SlimeFungusConfig(
               TinkerTags.BlockItems.SLIMY_SOIL.block(),
               TinkerWorld.bloodshroom.getLog().defaultBlockState(),
               TinkerWorld.slimeLeaves.get(FoliageType.ICHOR).defaultBlockState(),
               TinkerWorld.congealedSlime.get(SlimeType.ICHOR).defaultBlockState(),
               slimyFungusGrowThrough,
               false)));

    // ores
    RuleTest netherrack = new BlockMatchTest(Blocks.NETHERRACK);
    BlockState cobaltOre = TinkerWorld.cobaltOre.get().defaultBlockState();
    context.register(configuredSmallCobaltOre, new OreFeature(netherrack, cobaltOre, 4));
    context.register(configuredLargeCobaltOre, new OreFeature(netherrack, cobaltOre, 6));
    BlockState arditeOre = TinkerWorld.arditeOre.get().defaultBlockState();
    context.register(configuredSmallArditeOre, new OreFeature(netherrack, arditeOre, 4));
    context.register(configuredLargeArditeOre, new OreFeature(netherrack, arditeOre, 6));

    // geodes
    configureGeode(context, configuredEarthGeode, earthGeode, Blocks.CALCITE, Blocks.CLAY, TinkerWorld.steelCluster,
                   new GeodeLayerSettings(1.7D, 2.2D, 3.2D, 5.2D), new GeodeCrackSettings(0.95D, 2.0D, 2), UniformInt.of(6, 9), UniformInt.of(3, 4), UniformInt.of(1, 2), 16, 1);
    configureGeode(context, configuredSkyGeode, skyGeode, Blocks.CALCITE, Blocks.MOSSY_COBBLESTONE, TinkerWorld.steelCluster,
                   new GeodeLayerSettings(1.7D, 2.2D, 3.2D, 4.2D), new GeodeCrackSettings(0.95D, 2.0D, 2), UniformInt.of(4, 7), UniformInt.of(3, 4), UniformInt.of(1, 2), 16, 1);
    configureGeode(context, configuredIchorGeode, ichorGeode, Blocks.CALCITE, Blocks.NETHERRACK, TinkerWorld.cobaltCluster,
                   new GeodeLayerSettings(1.7D, 2.2D, 3.2D, 4.2D), new GeodeCrackSettings(0.75D, 2.0D, 2), UniformInt.of(4, 6), UniformInt.of(3, 4), UniformInt.of(1, 2), 24, 2);
    configureGeode(context, configuredEnderGeode, enderGeode, Blocks.CALCITE, Blocks.END_STONE, TinkerWorld.knightmetalCluster,
                   new GeodeLayerSettings(1.7D, 2.2D, 3.2D, 5.2D), new GeodeCrackSettings(0.45, 1.0D, 2), UniformInt.of(4, 10), UniformInt.of(3, 4), UniformInt.of(1, 2), 16, 10000);
  }

  /** Registers all structures */
  private static void registerPlacedFeatures(BootstrapContext<PlacedFeature> context) {
    // ores
    register(context, placedSmallCobaltOre, configuredSmallCobaltOre, CountPlacement.of(5), InSquarePlacement.spread(), PlacementUtils.RANGE_8_8, BiomeFilter.biome());
    register(context, placedLargeCobaltOre, configuredLargeCobaltOre, CountPlacement.of(3), InSquarePlacement.spread(), HeightRangePlacement.triangle(VerticalAnchor.absolute(8), VerticalAnchor.absolute(32)), BiomeFilter.biome());
    register(context, placedSmallArditeOre, configuredSmallArditeOre, CountPlacement.of(3), InSquarePlacement.spread(), PlacementUtils.RANGE_8_8, BiomeFilter.biome());
    register(context, placedLargeArditeOre, configuredLargeArditeOre, CountPlacement.of(3), InSquarePlacement.spread(), HeightRangePlacement.triangle(VerticalAnchor.belowTop(32), VerticalAnchor.belowTop(8)), BiomeFilter.biome());

    // geodes
    placeGeode(context, placedEarthGeode, configuredEarthGeode, RarityFilter.onAverageOnceEvery(256), HeightRangePlacement.uniform(VerticalAnchor.aboveBottom(6),  VerticalAnchor.aboveBottom(54)));
    placeGeode(context, placedSkyGeode,   configuredSkyGeode,   RarityFilter.onAverageOnceEvery(128), HeightRangePlacement.uniform(VerticalAnchor.aboveBottom(24), VerticalAnchor.absolute(30)));
    placeGeode(context, placedIchorGeode, configuredIchorGeode, RarityFilter.onAverageOnceEvery(52),  HeightRangePlacement.uniform(VerticalAnchor.belowTop(48),    VerticalAnchor.belowTop(16)));
    placeGeode(context, placedEnderGeode, configuredEnderGeode, RarityFilter.onAverageOnceEvery(256), HeightRangePlacement.uniform(VerticalAnchor.aboveBottom(16), VerticalAnchor.aboveBottom(64)));
  }

  /** Registers all structures */
  private static void registerStructures(BootstrapContext<Structure> context) {
    HolderGetter<Biome> biomes = context.lookup(Registries.BIOME);
    HolderGetter<Feature> features = context.lookup(Registries.FEATURE);
    // no island near where people live, and none in or over the Overworld's clouds (the Aether may lie above them)
    HolderSet<Structure> settlements = context.lookup(Registries.STRUCTURE).getOrThrow(TinkerStructures.settlements);
    Solitude sea = new Solitude(settlements, SETTLEMENT_CHUNKS, Integer.MAX_VALUE);
    Solitude underClouds = new Solitude(settlements, SETTLEMENT_CHUNKS, 165);
    // earthslime island
    context.register(earthSlimeIsland, IslandStructure.seaBuilder()
      .addDefaultTemplates(getResource("islands/earth/"))
      .addTree(features.getOrThrow(earthSlimeIslandTree), 1)
      .addTree(features.getOrThrow(skySlimeIslandTree), 1)
      .addSlimyGrass(FoliageType.EARTH)
      .solitude(sea)
      .build(new StructureSettings(biomes.getOrThrow(TinkerTags.Biomes.EARTHSLIME_ISLANDS), monsterOverride(EntityTypes.SLIME, 4, 4), Decoration.SURFACE_STRUCTURES, TerrainAdjustment.NONE)));
    // skyslime island
    context.register(skySlimeIsland, IslandStructure.skyBuilder()
      .addDefaultTemplates(getResource("islands/sky/"))
      .addTree(features.getOrThrow(earthSlimeIslandTree), 1)
      .addTree(features.getOrThrow(skySlimeIslandTree), 3)
      .addSlimyGrass(FoliageType.SKY)
      .vines(TinkerWorld.skySlimeVine.get())
      .solitude(underClouds)
      .build(new StructureSettings(biomes.getOrThrow(TinkerTags.Biomes.SKYSLIME_ISLANDS), monsterOverride(TinkerWorld.skySlimeEntity.get(), 3, 4), Decoration.SURFACE_STRUCTURES, TerrainAdjustment.NONE)));
    // skyslime ocean variant, for those who don't like the sky ones
    context.register(oceanSkyslimeIsland, IslandStructure.seaBuilder()
      .addDefaultTemplates(getResource("islands/sky/"))
      .addTree(features.getOrThrow(earthSlimeIslandTree), 1)
      .addTree(features.getOrThrow(skySlimeIslandTree), 1)
      .addSlimyGrass(FoliageType.SKY)
      .solitude(sea)
      .build(new StructureSettings(biomes.getOrThrow(TinkerTags.Biomes.EARTHSLIME_ISLANDS), monsterOverride(TinkerWorld.skySlimeEntity.get(), 3, 4), Decoration.SURFACE_STRUCTURES, TerrainAdjustment.NONE)));
    // clay island
    context.register(clayIsland, IslandStructure.skyBuilder().addDefaultTemplates(getResource("islands/dirt/"))
      .addTree(features.getOrThrow(TreeFeatures.OAK), 4)
      .addTree(features.getOrThrow(TreeFeatures.BIRCH), 3)
      .addTree(features.getOrThrow(TreeFeatures.SPRUCE), 2)
      .addTree(features.getOrThrow(TreeFeatures.ACACIA), 1)
      .addTree(features.getOrThrow(TreeFeatures.JUNGLE_TREE_NO_VINE), 1)
      .addGrass(Blocks.SHORT_GRASS, 7)
      .addGrass(Blocks.FERN, 1)
      .solitude(underClouds)
      .build(new StructureSettings(biomes.getOrThrow(TinkerTags.Biomes.CLAY_ISLANDS), monsterOverride(TinkerWorld.terracubeEntity.get(), 2, 4), Decoration.SURFACE_STRUCTURES, TerrainAdjustment.NONE)));
    // blood island
    context.register(bloodIsland, IslandStructure.seaBuilder().addDefaultTemplates(getResource("islands/blood/"))
      .addTree(features.getOrThrow(bloodSlimeIslandFungus), 1)
      .addSlimyGrass(FoliageType.BLOOD)
      .solitude(sea)
      .build(new StructureSettings(biomes.getOrThrow(TinkerTags.Biomes.BLOOD_ISLANDS), monsterOverride(EntityTypes.MAGMA_CUBE, 4, 6), Decoration.UNDERGROUND_DECORATION, TerrainAdjustment.NONE)));
    // enderslime
    context.register(endSlimeIsland, IslandStructure.skyBuilder().addDefaultTemplates(getResource("islands/ender/"))
      .addTree(features.getOrThrow(enderSlimeTree), 3)
      .addTree(features.getOrThrow(enderSlimeTreeTall), 17)
      .addSlimyGrass(FoliageType.ENDER)
      .vines(TinkerWorld.enderSlimeVine.get())
      .solitude(sea)
      .build(new StructureSettings(biomes.getOrThrow(TinkerTags.Biomes.ENDERSLIME_ISLANDS), monsterOverride(TinkerWorld.enderSlimeEntity.get(), 4, 4), Decoration.SURFACE_STRUCTURES, TerrainAdjustment.NONE)));
  }

  /** Registers all structures */
  private static void registerStructureSets(BootstrapContext<StructureSet> context) {
    HolderGetter<Structure> structures = context.lookup(Registries.STRUCTURE);
    // about half as many as Tinkers' own: it spaces these 30, 35, 15 and 25 chunks apart
    context.register(overworldOceanIsland, structureSet(42, 12, RandomSpreadType.LINEAR, 25988585,  0.5f, entry(structures, earthSlimeIsland, 1), entry(structures, oceanSkyslimeIsland, 1)));
    context.register(overworldSkyIsland,   structureSet(50, 6, RandomSpreadType.LINEAR, 14357800,  0.5f,  entry(structures, skySlimeIsland, 4), entry(structures, clayIsland, 1)));
    context.register(netherOceanIsland,    structureSet(21, 10, RandomSpreadType.LINEAR, 65245622,  0.5f, entry(structures, bloodIsland, 1)));
    context.register(endSkyIsland,         structureSet(35, 8, RandomSpreadType.LINEAR, 368963602, 0.5f, entry(structures, endSlimeIsland, 1)));
  }


  /* Helpers */

  /* Features */

  /** Configures a geode feature */
  private static void configureGeode(BootstrapContext<Feature> context, ResourceKey<Feature> key, GeodeItemObject geode,
                                     Block middleLayer, Block outerLayer, @Nullable Supplier<? extends Block> extraCluster, GeodeLayerSettings layerSettings, GeodeCrackSettings crackSettings,
                                     IntProvider outerWall, IntProvider distributionPoints, IntProvider pointOffset, int genOffset, int invalidBlocks) {
    // allow adding in an extra cluster type to the geode
    Stream<BlockState> buds = Arrays.stream(BudSize.values()).map(type -> geode.getBud(type).defaultBlockState());
    if (extraCluster != null) {
      buds = Stream.concat(buds, Stream.of(extraCluster.get().defaultBlockState()));
    }
    HolderGetter<Block> blocks = context.lookup(Registries.BLOCK);
    context.register(key, new GeodeFeature(
      new GeodeBlockSettings(BlockStateProvider.holderOf(Blocks.AIR),
                             BlockStateProvider.holderOf(geode.getBlock()),
                             BlockStateProvider.holderOf(geode.getBudding()),
                             BlockStateProvider.holderOf(middleLayer), BlockStateProvider.holderOf(outerLayer),
                             buds.toList(),
                             blocks.getOrThrow(BlockTags.FEATURES_CANNOT_REPLACE), blocks.getOrThrow(BlockTags.GEODE_INVALID_BLOCKS)),
      layerSettings, crackSettings, 0.335, 0.083, true, outerWall, distributionPoints, pointOffset, -genOffset, genOffset, 0.05D, invalidBlocks)
    );
  }


  /* Placed features */

  /** Registers a placed feature */
  private static void register(BootstrapContext<PlacedFeature> context, ResourceKey<PlacedFeature> key, ResourceKey<Feature> feature, PlacementModifier... placement) {
    context.register(key, new PlacedFeature(context.lookup(Registries.FEATURE).getOrThrow(feature), List.of(placement)));
  }

  /** Registers a placed feature */
  private static void placeGeode(BootstrapContext<PlacedFeature> context, ResourceKey<PlacedFeature> key, ResourceKey<Feature> feature, RarityFilter rarity, HeightRangePlacement height) {
    register(context, key, feature, rarity, InSquarePlacement.spread(), height, BiomeFilter.biome());
  }

  /* Structure sets */

  /** Saves a structure set */
  private static StructureSet structureSet(int spacing, int separation, RandomSpreadType spreadType, int salt, float frequency, StructureSelectionEntry... structures) {
    return new StructureSet(List.of(structures), new RandomSpreadStructurePlacement(Vec3i.ZERO, FrequencyReductionMethod.DEFAULT, frequency, salt, Optional.empty(), spacing, separation, spreadType));
  }

  /** Creates an entry for a registry object */
  private static StructureSelectionEntry entry(HolderGetter<Structure> structures, ResourceKey<Structure> structure, int weight) {
    return new StructureSelectionEntry(structures.getOrThrow(structure), weight);
  }


  /* Biome modifiers */

  /** Creates a spawn override for a single mob */
  private static Map<MobCategory,StructureSpawnOverride> monsterOverride(EntityType<?> entity, int min, int max) {
    return Map.of(MobCategory.MONSTER, new StructureSpawnOverride(BoundingBoxType.STRUCTURE, WeightedList.of(new MobSpawnSettings.SpawnerData(entity, UniformInt.of(min, max)))));
  }
}
