package slimeknights.tconstruct.world;

import slimeknights.tconstruct.TConstruct;
import java.util.Optional;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.core.Direction;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.DispenseItemBehavior;
import net.minecraft.core.dispenser.OptionalDispenseItemBehavior;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.core.dispenser.EquipmentDispenseItemBehavior;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTab.ItemDisplayParameters;
import net.minecraft.world.item.CreativeModeTab.Output;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.StandingAndWallBlockItem;
import net.minecraft.world.waypoints.Waypoint;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SkullBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.WallSkullBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockBehaviour.OffsetType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import com.jaymostinkering.neo.bus.SubscribeEvent;
import com.jaymostinkering.neo.fml.event.lifecycle.FMLCommonSetupEvent;
import com.jaymostinkering.neo.event.BlockEntityTypeAddBlocksEvent;
import com.jaymostinkering.neo.event.entity.EntityAttributeCreationEvent;
import com.jaymostinkering.neo.event.entity.RegisterSpawnPlacementsEvent;
import com.jaymostinkering.neo.registries.DeferredBlock;
import com.jaymostinkering.neo.registries.DeferredHolder;
import com.jaymostinkering.neo.registries.DeferredItem;
import org.jetbrains.annotations.ApiStatus.Internal;
import slimeknights.mantle.registration.object.EntityObject;
import slimeknights.mantle.registration.object.EnumObject;
import slimeknights.mantle.registration.object.WoodBlockObject;
import slimeknights.mantle.registration.object.WoodBlockObject.WoodVariant;
import slimeknights.tconstruct.common.Sounds;
import slimeknights.tconstruct.common.TinkerModule;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.common.registration.object.GeodeItemObject;
import slimeknights.tconstruct.common.registration.object.GeodeItemObject.BudSize;
import slimeknights.tconstruct.library.loot.equipment.MobEquipmentManager;
import slimeknights.tconstruct.library.utils.Util;
import slimeknights.tconstruct.shared.TinkerCommons;
import slimeknights.tconstruct.shared.TinkerMaterials;
import slimeknights.tconstruct.shared.block.SlimeType;
import slimeknights.tconstruct.tools.TinkerModifiers;
import slimeknights.tconstruct.world.block.CongealedSlimeBlock;
import slimeknights.tconstruct.world.block.CrystalClusterBlock;
import slimeknights.tconstruct.world.block.DirtType;
import slimeknights.tconstruct.world.block.FoliageType;
import slimeknights.tconstruct.world.block.PiglinHeadBlock;
import slimeknights.tconstruct.world.block.PiglinWallHeadBlock;
import slimeknights.tconstruct.world.block.SlimeFungusBlock;
import slimeknights.tconstruct.world.block.SlimeGrassBlock;
import slimeknights.tconstruct.world.block.SlimeLeavesBlock;
import slimeknights.tconstruct.world.block.SlimeNyliumBlock;
import slimeknights.tconstruct.world.block.SlimePropaguleBlock;
import slimeknights.tconstruct.world.block.SlimePropaguleLeavesBlock;
import slimeknights.tconstruct.world.block.SlimeRootsBlock;
import slimeknights.tconstruct.world.block.SlimeSaplingBlock;
import slimeknights.tconstruct.world.block.SlimeTallGrassBlock;
import slimeknights.tconstruct.world.block.SlimeVineBlock;
import slimeknights.tconstruct.world.block.StickySlimeBlock;
import slimeknights.tconstruct.world.entity.EnderSlimeEntity;
import slimeknights.tconstruct.world.entity.SkySlimeEntity;
import slimeknights.tconstruct.world.entity.SlimePlacementPredicate;
import slimeknights.tconstruct.world.entity.TerracubeEntity;
import slimeknights.tconstruct.world.item.EndermanHeadItem;
import slimeknights.tconstruct.world.item.SlimeGrassSeedItem;
import slimeknights.tconstruct.world.worldgen.trees.SlimeTree;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Contains blocks and items relevant to structures and world gen
 */
@SuppressWarnings("unused")
public final class TinkerWorld extends TinkerModule {
  public TinkerWorld() {
    MobEquipmentManager.init();
  }

  /*
   * Block base properties
   */

  /*
   * Metals
   */
  // ores
  public static final DeferredBlock<Block> cobaltOre = BLOCKS.register("cobalt_ore", () -> new Block(builder(MapColor.NETHER, SoundType.NETHER_ORE).instrument(NoteBlockInstrument.BASEDRUM).requiresCorrectToolForDrops().strength(10.0F)));
  public static final DeferredBlock<Block> rawCobaltBlock = BLOCKS.register("raw_cobalt_block", () -> new Block(builder(MapColor.COLOR_BLUE, SoundType.NETHER_ORE).instrument(NoteBlockInstrument.BASEDRUM).requiresCorrectToolForDrops().strength(6.0f, 7.0f)));
  public static final DeferredItem<Item> rawCobalt = ITEMS.register("raw_cobalt", ITEM_PROPS);
  public static final DeferredBlock<Block> arditeOre = BLOCKS.register("ardite_ore", () -> new Block(builder(MapColor.NETHER, SoundType.NETHER_ORE).instrument(NoteBlockInstrument.BASEDRUM).requiresCorrectToolForDrops().strength(10.0F)));
  public static final DeferredBlock<Block> rawArditeBlock = BLOCKS.register("raw_ardite_block", () -> new Block(builder(MapColor.COLOR_ORANGE, SoundType.NETHER_ORE).instrument(NoteBlockInstrument.BASEDRUM).requiresCorrectToolForDrops().strength(6.0f, 7.0f)));
  public static final DeferredItem<Item> rawArdite = ITEMS.register("raw_ardite", ITEM_PROPS);

  // shards
  public static final DeferredItem<Item> steelShard = ITEMS.registerFixedTooltip("steel_shard");
  public static final DeferredItem<Item> cobaltShard = ITEMS.registerFixedTooltip("cobalt_shard");
  public static final DeferredItem<Item> knightmetalShard = ITEMS.registerFixedTooltip("knightmetal_shard");
  public static final DeferredBlock<Block> steelCluster = BLOCKS.register("steel_cluster", () -> new CrystalClusterBlock(Sounds.SKY_CRYSTAL_CHIME.getSound(), 7, 3, clusterProps().mapColor(MapColor.STONE).lightLevel(state -> 5).sound(SoundType.METAL)), TOOLTIP_BLOCK_ITEM);
  public static final DeferredBlock<Block> cobaltCluster = BLOCKS.register("cobalt_cluster", () -> new CrystalClusterBlock(Sounds.ICHOR_CRYSTAL_CHIME.getSound(), 7, 3, clusterProps().mapColor(MapColor.COLOR_BLUE).lightLevel(state -> 8).sound(SoundType.NETHERITE_BLOCK)), TOOLTIP_BLOCK_ITEM);
  public static final DeferredBlock<Block> knightmetalCluster = BLOCKS.register("knightmetal_cluster", () -> new CrystalClusterBlock(Sounds.ENDER_CRYSTAL_CHIME.getSound(), 7, 3, clusterProps().mapColor(MapColor.GRASS).lightLevel(state -> 12).sound(SoundType.NETHERITE_BLOCK)), TOOLTIP_BLOCK_ITEM);

  // slime
  public static final EnumObject<SlimeType,Block> slime = Util.make(() -> {
    Function<SlimeType,BlockBehaviour.Properties> slimeProps = type -> builder(type.getMapColor(), SoundType.SLIME_BLOCK).friction(0.8F).sound(SoundType.SLIME_BLOCK).noOcclusion();
    return EnumObject.builder(SlimeType.class, Block::builtInRegistryHolder)
      .put(SlimeType.EARTH, Blocks.SLIME_BLOCK)
      // sky slime: sticks to anything, but will not pull back
      .put(SlimeType.SKY,   BLOCKS.register("sky_slime", () -> new StickySlimeBlock(slimeProps.apply(SlimeType.SKY), (state, other) -> true), TOOLTIP_BLOCK_ITEM))
      // ichor: does not stick to self, but sticks to anything else
      .put(SlimeType.ICHOR, BLOCKS.register("ichor_slime", () -> new StickySlimeBlock(slimeProps.apply(SlimeType.ICHOR).lightLevel(s -> SlimeType.ICHOR.getLightLevel()),
                                                                                      (state, other) -> other.getBlock() != state.getBlock()), TOOLTIP_BLOCK_ITEM))
      // ender: only sticks to self
      .put(SlimeType.ENDER, BLOCKS.register("ender_slime", () -> new StickySlimeBlock(slimeProps.apply(SlimeType.ENDER), (state, other) -> other.getBlock() == state.getBlock()), TOOLTIP_BLOCK_ITEM))
      // blood slime: not sticky, and honey won't stick to it, good for bounce pads
      .build();
  });
  public static final EnumObject<SlimeType,Block> congealedSlime = BLOCKS.registerEnum(SlimeType.values(), "congealed_slime", type -> new CongealedSlimeBlock(builder(type.getMapColor(), SoundType.SLIME_BLOCK).strength(0.5F).friction(0.5F).lightLevel(s -> type.getLightLevel())), TOOLTIP_BLOCK_ITEM);

  // island blocks
  public static final EnumObject<DirtType,Block> slimeDirt = BLOCKS.registerEnum(DirtType.TINKER, "slime_dirt", (type) -> new Block(builder(type.getMapColor(), SoundType.SLIME_BLOCK).strength(1.9f)), TOOLTIP_BLOCK_ITEM);
  public static final EnumObject<DirtType,Block> allDirt = EnumObject.builder(DirtType.class, Block::builtInRegistryHolder).put(DirtType.VANILLA, Blocks.DIRT).putAll(slimeDirt).build();

  /** Grass variants, the name represents the dirt type */
  public static final EnumObject<FoliageType, Block> vanillaSlimeGrass, earthSlimeGrass, skySlimeGrass, enderSlimeGrass, ichorSlimeGrass;
  /** Map of dirt type to slime grass type. Each slime grass is a map from foliage to grass type */
  public static final Map<DirtType, EnumObject<FoliageType, Block>> slimeGrass = new EnumMap<>(DirtType.class);

	static {
    Function<FoliageType,BlockBehaviour.Properties> slimeGrassProps = type -> builder(type.getMapColor(), SoundType.SLIME_BLOCK).strength(2.0f).requiresCorrectToolForDrops().randomTicks();
    Function<FoliageType, Block> slimeGrassRegister = type -> type.isNether() ? new SlimeNyliumBlock(slimeGrassProps.apply(type), type) : new SlimeGrassBlock(slimeGrassProps.apply(type), type);
    // blood is not an exact match for vanilla, but close enough
    FoliageType[] values = FoliageType.values();
    vanillaSlimeGrass = BLOCKS.registerEnum(values, "vanilla_slime_grass", slimeGrassRegister, TOOLTIP_BLOCK_ITEM);
    earthSlimeGrass   = BLOCKS.registerEnum(values, "earth_slime_grass",   slimeGrassRegister, TOOLTIP_BLOCK_ITEM);
    skySlimeGrass     = BLOCKS.registerEnum(values, "sky_slime_grass",     slimeGrassRegister, TOOLTIP_BLOCK_ITEM);
    enderSlimeGrass   = BLOCKS.registerEnum(values, "ender_slime_grass",   slimeGrassRegister, TOOLTIP_BLOCK_ITEM);
    ichorSlimeGrass   = BLOCKS.registerEnum(values, "ichor_slime_grass",   slimeGrassRegister, TOOLTIP_BLOCK_ITEM);
    slimeGrass.put(DirtType.VANILLA, vanillaSlimeGrass);
    slimeGrass.put(DirtType.EARTH, earthSlimeGrass);
    slimeGrass.put(DirtType.SKY,   skySlimeGrass);
    slimeGrass.put(DirtType.ENDER, enderSlimeGrass);
    slimeGrass.put(DirtType.ICHOR, ichorSlimeGrass);
  }
  public static final EnumObject<FoliageType,Item> slimeGrassSeeds = ITEMS.registerEnum(FoliageType.values(), "slime_grass_seeds", type -> new SlimeGrassSeedItem(ITEM_PROPS, type));

  /** Creates a wood variant properties function */
  private static Function<WoodVariant,BlockBehaviour.Properties> createSlimewood(MapColor planks, MapColor bark) {
    return type -> switch (type) {
      case WOOD -> BlockBehaviour.Properties.of().instrument(NoteBlockInstrument.BASS).mapColor(bark).sound(SoundType.WOOD).requiresCorrectToolForDrops();
      case LOG -> BlockBehaviour.Properties.of().instrument(NoteBlockInstrument.BASS).mapColor(state -> state.getValue(RotatedPillarBlock.AXIS) == Direction.Axis.Y ? planks : bark).sound(SoundType.WOOD).requiresCorrectToolForDrops();
      default -> BlockBehaviour.Properties.of().instrument(NoteBlockInstrument.BASS).mapColor(planks).sound(SoundType.SLIME_BLOCK);
    };
  }

  // wood
  public static final WoodBlockObject greenheart  = BLOCKS.registerWood("greenheart",  createSlimewood(MapColor.COLOR_LIGHT_GREEN, MapColor.COLOR_GREEN),     false);
  public static final WoodBlockObject skyroot     = BLOCKS.registerWood("skyroot",     createSlimewood(MapColor.COLOR_CYAN,        MapColor.TERRACOTTA_CYAN), false);
  public static final WoodBlockObject bloodshroom = BLOCKS.registerWood("bloodshroom", createSlimewood(MapColor.COLOR_RED,         MapColor.COLOR_ORANGE),    false);
  public static final WoodBlockObject enderbark   = BLOCKS.registerWood("enderbark",   createSlimewood(MapColor.COLOR_BLACK,       MapColor.COLOR_BLACK),     false);
  public static final DeferredBlock<Block> enderbarkRoots = BLOCKS.register("enderbark_roots", () -> new SlimeRootsBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).instrument(NoteBlockInstrument.BASS).strength(0.7F).randomTicks().sound(SoundType.MANGROVE_ROOTS).noOcclusion().isSuffocating(NEVER).isViewBlocking((state, level, pos, box) -> false).noOcclusion()));
  public static final EnumObject<SlimeType,Block> slimyEnderbarkRoots = BLOCKS.registerEnum(SlimeType.values(), "enderbark_roots", type -> new Block(BlockBehaviour.Properties.of().mapColor(type.getMapColor()).strength(0.7F).sound(SoundType.MUDDY_MANGROVE_ROOTS).lightLevel(s -> type.getLightLevel())));

  // plants
  public static final EnumObject<FoliageType,Block> slimeFern, slimeTallGrass;
  static {
    Function<FoliageType,BlockBehaviour.Properties> props = type -> {
      BlockBehaviour.Properties properties = BlockBehaviour.Properties.of().mapColor(type.getMapColor());
      if (type.isNether()) {
        properties.sound(SoundType.ROOTS).offsetType(OffsetType.XZ);
      } else {
        properties.sound(SoundType.GRASS).offsetType(OffsetType.XYZ);
      }
      return properties.replaceable().instabreak().noCollision().pushReaction(PushReaction.POPPED);
    };
    slimeFern = BLOCKS.registerEnum(FoliageType.values(), "slime_fern", type -> new SlimeTallGrassBlock(props.apply(type), type));
    slimeTallGrass = BLOCKS.registerEnum(FoliageType.values(), "slime_tall_grass", type -> new SlimeTallGrassBlock(props.apply(type), type));
  }
  public static final EnumObject<FoliageType,Block> pottedSlimeFern = BLOCKS.registerPottedEnum("slime_fern", slimeFern);

  // trees
  public static final EnumObject<FoliageType,Block> slimeSapling = Util.make(() -> {
    Function<FoliageType,BlockBehaviour.Properties> props = type -> builder(type.getMapColor(), type.isNether() ? SoundType.FUNGUS : SoundType.GRASS).instabreak().noCollision().pushReaction(PushReaction.POPPED);
    return EnumObject.<FoliageType,Block>builder(FoliageType.class)
      .putAll(BLOCKS.registerEnum(FoliageType.OVERWORLD, "slime_sapling", (type) -> new SlimeSaplingBlock(SlimeTree.getTree(type), props.apply(type).randomTicks()), TOOLTIP_BLOCK_ITEM))
      .put(FoliageType.BLOOD, BLOCKS.register("blood_slime_sapling", () -> new SlimeFungusBlock(TinkerStructures.bloodSlimeFungus, props.apply(FoliageType.BLOOD)), TOOLTIP_BLOCK_ITEM))
      .put(FoliageType.ICHOR, BLOCKS.register("ichor_slime_sapling", () -> new SlimeFungusBlock(TinkerStructures.ichorSlimeFungus, props.apply(FoliageType.ICHOR))))
      .put(FoliageType.ENDER, BLOCKS.register("ender_slime_sapling", () -> new SlimePropaguleBlock(SlimeTree.ENDERBARK, props.apply(FoliageType.ENDER).randomTicks()), TOOLTIP_BLOCK_ITEM))
      .build();
  });
  public static final EnumObject<FoliageType,Block> pottedSlimeSapling = BLOCKS.registerPottedEnum(FoliageType.values(), "slime_sapling", slimeSapling);
  public static final EnumObject<FoliageType,Block> slimeLeaves = EnumObject.builder(FoliageType.class, Block::builtInRegistryHolder)
    .putAll(BLOCKS.registerEnum(FoliageType.OVERWORLD, "slime_leaves", type -> new SlimeLeavesBlock(builder(type.getMapColor(), SoundType.GRASS).strength(1.0f).randomTicks().noOcclusion().isValidSpawn(Blocks::never).isSuffocating(NEVER).isViewBlocking((state, level, pos, box) -> false).pushReaction(PushReaction.POPPED).isRedstoneConductor(NEVER), type)))
    .putAll(BLOCKS.registerEnum(FoliageType.NETHER, "slime_leaves", type -> new Block(builder(type.getMapColor(), SoundType.WART_BLOCK).strength(1.5F).isValidSpawn((s, w, p, e) -> false))))
    .put(FoliageType.ENDER, BLOCKS.register("ender_slime_leaves", () -> new SlimePropaguleLeavesBlock(builder(FoliageType.ENDER.getMapColor(), SoundType.GRASS).strength(1.0f).randomTicks().noOcclusion().isValidSpawn(Blocks::never).isSuffocating(NEVER).isViewBlocking((state, level, pos, box) -> false).pushReaction(PushReaction.POPPED).isRedstoneConductor(NEVER), FoliageType.ENDER)))
    .build();

  // slime vines
  public static final DeferredBlock<SlimeVineBlock> skySlimeVine, enderSlimeVine;
  static {
    Function<SlimeType,BlockBehaviour.Properties> props = type -> builder(type.getMapColor(), SoundType.GRASS).replaceable().strength(0.75F).noCollision().randomTicks().pushReaction(PushReaction.POPPED);
    skySlimeVine = BLOCKS.register("sky_slime_vine", () -> new SlimeVineBlock(props.apply(SlimeType.SKY), SlimeType.SKY));
    enderSlimeVine = BLOCKS.register("ender_slime_vine", () -> new SlimeVineBlock(props.apply(SlimeType.ENDER), SlimeType.ENDER));
  }

  // geodes
  // earth
  public static final GeodeItemObject earthGeode = BLOCKS.registerGeode("earth_slime_crystal", MapColor.COLOR_LIGHT_GREEN, Sounds.EARTH_CRYSTAL, Sounds.EARTH_CRYSTAL_CHIME.getSound(), Sounds.EARTH_CRYSTAL_CLUSTER, 3, ITEM_PROPS);
  public static final ResourceKey<Feature> configuredEarthGeode = key(Registries.FEATURE, "earth_geode");
  public static final ResourceKey<PlacedFeature> placedEarthGeode = key(Registries.PLACED_FEATURE, "earth_geode");
  // sky
  public static final GeodeItemObject skyGeode   = BLOCKS.registerGeode("sky_slime_crystal", MapColor.COLOR_BLUE, Sounds.SKY_CRYSTAL, Sounds.SKY_CRYSTAL_CHIME.getSound(), Sounds.SKY_CRYSTAL_CLUSTER, 0, ITEM_PROPS);
  public static final ResourceKey<Feature> configuredSkyGeode = key(Registries.FEATURE, "sky_geode");
  public static final ResourceKey<PlacedFeature> placedSkyGeode = key(Registries.PLACED_FEATURE, "sky_geode");
  // ichor
  public static final GeodeItemObject ichorGeode = BLOCKS.registerGeode("ichor_slime_crystal", MapColor.COLOR_ORANGE, Sounds.ICHOR_CRYSTAL, Sounds.ICHOR_CRYSTAL_CHIME.getSound(), Sounds.ICHOR_CRYSTAL_CLUSTER, 10, ITEM_PROPS);
  public static final ResourceKey<Feature> configuredIchorGeode = key(Registries.FEATURE, "ichor_geode");
  public static final ResourceKey<PlacedFeature> placedIchorGeode = key(Registries.PLACED_FEATURE, "ichor_geode");
  // ender
  public static final GeodeItemObject enderGeode = BLOCKS.registerGeode("ender_slime_crystal", MapColor.COLOR_PURPLE, Sounds.ENDER_CRYSTAL, Sounds.ENDER_CRYSTAL_CHIME.getSound(), Sounds.ENDER_CRYSTAL_CLUSTER, 7, ITEM_PROPS);
  public static final ResourceKey<Feature> configuredEnderGeode = key(Registries.FEATURE, "ender_geode");
  public static final ResourceKey<PlacedFeature> placedEnderGeode = key(Registries.PLACED_FEATURE, "ender_geode");


  // heads
  public static final EnumObject<TinkerHeadType,Block> heads = BLOCKS.registerEnumNoItem(TinkerHeadType.values(), "head", TinkerWorld::makeHead);
  public static final EnumObject<TinkerHeadType,Block> wallHeads = BLOCKS.registerEnumNoItem(TinkerHeadType.values(), "wall_head", TinkerWorld::makeWallHead);
  public static final EnumObject<TinkerHeadType,Item> headItems = ITEMS.registerEnum(TinkerHeadType.values(), "head", TinkerWorld::makeHeadItem);

  /*
   * Entities
   */
  // our own copy of the slime to make spawning a bit easier
  public static final EntityObject<SkySlimeEntity> skySlimeEntity = ENTITIES.registerWithEgg("sky_slime", () ->
    EntityType.Builder.of(SkySlimeEntity::new, MobCategory.MONSTER)
                      .clientTrackingRange(20)
                      .sized(2.04F, 2.04F), 0x47eff5, 0xacfff4);
  public static final EntityObject<EnderSlimeEntity> enderSlimeEntity = ENTITIES.registerWithEgg("ender_slime", () ->
    EntityType.Builder.of(EnderSlimeEntity::new, MobCategory.MONSTER)
                      .clientTrackingRange(32)
                      .sized(2.04F, 2.04F), 0x6300B0, 0xD37CFF);
  public static final EntityObject<TerracubeEntity> terracubeEntity = ENTITIES.registerWithEgg("terracube", () ->
    EntityType.Builder.of(TerracubeEntity::new, MobCategory.MONSTER)
                      .clientTrackingRange(8)
                      .sized(2.04F, 2.04F), 0xAFB9D6, 0xA1A7B1);


  /*
   * Particles
   */
  public static final DeferredHolder<ParticleType<?>,SimpleParticleType> skySlimeParticle = PARTICLE_TYPES.register("sky_slime", () -> new SimpleParticleType(false));
  public static final DeferredHolder<ParticleType<?>,SimpleParticleType> enderSlimeParticle = PARTICLE_TYPES.register("ender_slime", () -> new SimpleParticleType(false));
  public static final DeferredHolder<ParticleType<?>,SimpleParticleType> terracubeParticle = PARTICLE_TYPES.register("terracube", () -> new SimpleParticleType(false));

  /*
   * Features
   */
  // small veins, standard distribution
  public static ResourceKey<Feature> configuredSmallCobaltOre = key(Registries.FEATURE, "cobalt_ore_small");
  public static ResourceKey<PlacedFeature> placedSmallCobaltOre = key(Registries.PLACED_FEATURE, "cobalt_ore_small");
  // large veins, around y=16, up to 48
  public static ResourceKey<Feature> configuredLargeCobaltOre = key(Registries.FEATURE, "cobalt_ore_large");
  public static ResourceKey<PlacedFeature> placedLargeCobaltOre = key(Registries.PLACED_FEATURE, "cobalt_ore_large");
  // ardite is rarer than cobalt, and its large veins hang under the Nether's roof where cobalt's lie low
  public static ResourceKey<Feature> configuredSmallArditeOre = key(Registries.FEATURE, "ardite_ore_small");
  public static ResourceKey<PlacedFeature> placedSmallArditeOre = key(Registries.PLACED_FEATURE, "ardite_ore_small");
  public static ResourceKey<Feature> configuredLargeArditeOre = key(Registries.FEATURE, "ardite_ore_large");
  public static ResourceKey<PlacedFeature> placedLargeArditeOre = key(Registries.PLACED_FEATURE, "ardite_ore_large");


  /*
   * Events
   */

  @SubscribeEvent
  void entityAttributes(EntityAttributeCreationEvent event) {
    event.put(skySlimeEntity.get(), Monster.createMonsterAttributes().build());
    event.put(enderSlimeEntity.get(), Monster.createMonsterAttributes().build());
    event.put(terracubeEntity.get(), Monster.createMonsterAttributes().build());
  }

  /** Sets all fire info for the given wood */
  private static void setWoodFireInfo(FireBlock fireBlock, WoodBlockObject wood) {
    // planks
    FlammableBlockRegistry.getDefaultInstance().add(wood.get(), 5, 20);
    FlammableBlockRegistry.getDefaultInstance().add(wood.getSlab(), 5, 20);
    FlammableBlockRegistry.getDefaultInstance().add(wood.getStairs(), 5, 20);
    FlammableBlockRegistry.getDefaultInstance().add(wood.getFence(), 5, 20);
    FlammableBlockRegistry.getDefaultInstance().add(wood.getFenceGate(), 5, 20);
    // logs
    FlammableBlockRegistry.getDefaultInstance().add(wood.getLog(), 5, 5);
    FlammableBlockRegistry.getDefaultInstance().add(wood.getStrippedLog(), 5, 5);
    FlammableBlockRegistry.getDefaultInstance().add(wood.getWood(), 5, 5);
    FlammableBlockRegistry.getDefaultInstance().add(wood.getStrippedWood(), 5, 5);
  }

  @SubscribeEvent
  void registerSpawnPlacement(RegisterSpawnPlacementsEvent event) {
    event.register(EntityTypes.SLIME, null, null, new SlimePlacementPredicate<>(TinkerTags.Blocks.EARTH_SLIME_SPAWN), RegisterSpawnPlacementsEvent.Operation.OR);
    event.register(skySlimeEntity.get(),   SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new SlimePlacementPredicate<>(TinkerTags.Blocks.SKY_SLIME_SPAWN), RegisterSpawnPlacementsEvent.Operation.OR);
    event.register(enderSlimeEntity.get(), SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new SlimePlacementPredicate<>(TinkerTags.Blocks.ENDER_SLIME_SPAWN), RegisterSpawnPlacementsEvent.Operation.OR);
    event.register(terracubeEntity.get(),  SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, TerracubeEntity::canSpawnHere, RegisterSpawnPlacementsEvent.Operation.OR);

  }

  @SubscribeEvent
  void addBlockEntityBlocks(BlockEntityTypeAddBlocksEvent event) {
    event.modify(BlockEntityTypes.SKULL, Stream.concat(
      TinkerWorld.heads.stream(),
      TinkerWorld.wallHeads.stream()
    ).toArray(Block[]::new));
  }

  @SubscribeEvent
  void commonSetup(final FMLCommonSetupEvent event) {
    event.enqueueWork(() -> {
      // head equipping
      DispenseItemBehavior dispenseArmor = new OptionalDispenseItemBehavior() {
        @Override
        protected ItemStack execute(BlockSource source, ItemStack stack) {
          this.setSuccess(EquipmentDispenseItemBehavior.dispenseEquipment(source, stack));
          return stack;
        }
      };
      TinkerWorld.heads.forEach(head -> DispenserBlock.registerBehavior(head, dispenseArmor));
    });

    // flammability
    event.enqueueWork(() -> {
      FireBlock fireblock = (FireBlock)Blocks.FIRE;
      // plants
      BiConsumer<FoliageType, Block> plantFireInfo = (type, block) -> {
        if (!type.isNether()) {
          FlammableBlockRegistry.getDefaultInstance().add(block, 30, 60);
        }
      };
      slimeLeaves.forEach(plantFireInfo);
      slimeTallGrass.forEach(plantFireInfo);
      slimeFern.forEach(plantFireInfo);
      // vines
      FlammableBlockRegistry.getDefaultInstance().add(skySlimeVine.get(), 15, 100);
      FlammableBlockRegistry.getDefaultInstance().add(enderSlimeVine.get(), 15, 100);
    });
  }


  /** Adds all relevant items to the creative tab */
  @Internal
  public static void addTabItems(ItemDisplayParameters itemDisplayParameters, Output output) {
    // ores
    output.accept(cobaltOre);
    output.accept(rawCobalt);
    output.accept(rawCobaltBlock);
    output.accept(arditeOre);
    output.accept(rawArdite);
    output.accept(rawArditeBlock);

    // monsters
    output.accept(terracubeEntity);
    output.accept(skySlimeEntity);
    output.accept(enderSlimeEntity);

    // mob drops
    output.accept(TinkerMaterials.necroticBone);
    output.accept(TinkerModifiers.dragonScale);
    // skip necronium head unless necronium is enabled
    headItems.forEach((type, head) -> output.accept(head));

    // earth is not in the loop as we only add congealed
    output.accept(congealedSlime.get(SlimeType.EARTH));
    for (SlimeType type : SlimeType.TINKER) {
      output.accept(TinkerCommons.slimeball.get(type));
      output.accept(slime.get(type));
      output.accept(congealedSlime.get(type));
    }

    // slime wood
    accept(output, greenheart);
    output.accept(slimeSapling.get(FoliageType.EARTH));
    output.accept(slimeLeaves.get(FoliageType.EARTH));
    accept(output, skyroot);
    output.accept(slimeSapling.get(FoliageType.SKY));
    output.accept(slimeLeaves.get(FoliageType.SKY));
    accept(output, bloodshroom);
    output.accept(slimeSapling.get(FoliageType.BLOOD));
    output.accept(slimeLeaves.get(FoliageType.BLOOD));
    accept(output, enderbark);
    output.accept(slimeSapling.get(FoliageType.ENDER));
    output.accept(slimeLeaves.get(FoliageType.ENDER));
    output.accept(enderbarkRoots);
    accept(output, slimyEnderbarkRoots);

    // slime foliage
    accept(output, slimeDirt);
    for (FoliageType type : FoliageType.VISIBLE) {
      output.accept(slimeTallGrass.get(type));
      output.accept(slimeFern.get(type));
      if (type == FoliageType.SKY) {
        output.accept(skySlimeVine);
      } else if (type == FoliageType.ENDER) {
        output.accept(enderSlimeVine);
      }
      output.accept(slimeGrassSeeds.get(type));
      output.accept(vanillaSlimeGrass.get(type));
      output.accept(earthSlimeGrass.get(type));
      output.accept(skySlimeGrass.get(type));
      output.accept(ichorSlimeGrass.get(type));
      output.accept(enderSlimeGrass.get(type));
    }

    // geodes
    accept(output, earthGeode);
    accept(output, skyGeode);
    output.accept(steelShard);
    output.accept(steelCluster);
    accept(output, ichorGeode);
    output.accept(cobaltShard);
    output.accept(cobaltCluster);
    accept(output, enderGeode);
    output.accept(knightmetalShard);
    output.accept(knightmetalCluster);
  }

  /** Add a geode to the creative tab */
  private static void accept(CreativeModeTab.Output output, GeodeItemObject geode) {
    output.accept(geode);
    output.accept(geode.getBlock());
    output.accept(geode.getBudding());
    for (BudSize size : BudSize.values()) {
      output.accept(geode.getBud(size));
    }
  }

  /* helpers */

  /** Creates a skull block for the given head type */
  private static SkullBlock makeHead(TinkerHeadType type) {
    // TODO: find a way for Forge to give me new instruments
    BlockBehaviour.Properties props = BlockBehaviour.Properties.of().strength(1.0F).pushReaction(PushReaction.POPPED);
    if (type.isPiglin()) {
      return new PiglinHeadBlock(type, props);
    }
    return new SkullBlock(type, props);
  }

  /** Creates a skull wall block for the given head type */
  private static WallSkullBlock makeWallHead(TinkerHeadType type) {
    BlockBehaviour.Properties props = BlockBehaviour.Properties.of().strength(1.0F).overrideLootTable(Optional.of(ResourceKey.create(Registries.LOOT_TABLE, TConstruct.getResource("blocks/" + type.getSerializedName() + "_head"))));
    if (type.isPiglin()) {
      return new PiglinWallHeadBlock(type, props);
    }
    return new WallSkullBlock(type, props);
  }

  /** Creates a skull wall block for the given head type */
  private static StandingAndWallBlockItem makeHeadItem(TinkerHeadType type) {
    // worn on the head and hidden from locator bars, as vanilla skulls
    Item.Properties properties = Waypoint.addHideAttribute(new Item.Properties().rarity(Rarity.UNCOMMON).equippableUnswappable(EquipmentSlot.HEAD));
    if (type == TinkerHeadType.ENDERMAN) {
      return new EndermanHeadItem(heads.get(type), wallHeads.get(type), Direction.DOWN, properties);
    }
    return new StandingAndWallBlockItem(heads.get(type), wallHeads.get(type), Direction.DOWN, properties);
  }

  /** Properties for a cluster of shards. */
  private static Properties clusterProps() {
    return BlockBehaviour.Properties.of().forceSolidOn().noOcclusion().randomTicks().strength(2.5f).requiresCorrectToolForDrops().pushReaction(PushReaction.POPPED);
  }
}
