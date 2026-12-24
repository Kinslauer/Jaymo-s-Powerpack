package slimeknights.tconstruct.smeltery;

import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.core.Direction;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTab.ItemDisplayParameters;
import net.minecraft.world.item.CreativeModeTab.Output;
import net.minecraft.world.item.CreativeModeTab.TabVisibility;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import com.jaymostinkering.neo.bus.SubscribeEvent;
import com.jaymostinkering.neo.fml.event.lifecycle.FMLCommonSetupEvent;
import com.jaymostinkering.neo.capabilities.Capabilities;
import com.jaymostinkering.neo.capabilities.ICapabilityProvider;
import com.jaymostinkering.neo.capabilities.RegisterCapabilitiesEvent;
import com.jaymostinkering.neo.fluids.FluidType;
import com.jaymostinkering.neo.fluids.capability.IFluidHandler;
import com.jaymostinkering.neo.fluids.capability.IFluidHandlerItem;
import com.jaymostinkering.neo.items.IItemHandler;
import com.jaymostinkering.neo.registries.DeferredBlock;
import com.jaymostinkering.neo.registries.DeferredItem;
import org.jetbrains.annotations.ApiStatus.Internal;
import slimeknights.mantle.block.GaugeBlock;
import slimeknights.mantle.registration.holder.DeferredBlockEntity;
import slimeknights.mantle.registration.holder.DeferredMenu;
import slimeknights.mantle.registration.object.BuildingBlockObject;
import slimeknights.mantle.registration.object.EnumObject;
import slimeknights.mantle.registration.object.FenceBuildingBlockObject;
import slimeknights.mantle.registration.object.WallBuildingBlockObject;
import slimeknights.mantle.util.RetexturedHelper;
import slimeknights.tconstruct.common.TinkerModule;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.common.registration.object.CastItemObject;
import slimeknights.tconstruct.fluids.TinkerFluids;
import slimeknights.tconstruct.library.fluid.item.FixedItemFluidHandler;
import slimeknights.tconstruct.library.fluid.item.StackedItemFluidTank;
import slimeknights.tconstruct.library.recipe.FluidValues;
import slimeknights.tconstruct.library.tools.item.armor.ModifiableArmorItem;
import slimeknights.tconstruct.library.tools.part.PartCastItem;
import slimeknights.tconstruct.shared.TinkerCommons;
import slimeknights.tconstruct.shared.block.ClearGlassPaneBlock;
import slimeknights.tconstruct.shared.block.PlaceBlockDispenserBehavior;
import slimeknights.tconstruct.shared.block.SoulGlassPaneBlock;
import slimeknights.tconstruct.smeltery.block.CastingBasinBlock;
import slimeknights.tconstruct.smeltery.block.CastingTableBlock;
import slimeknights.tconstruct.smeltery.block.CastingTankBlock;
import slimeknights.tconstruct.smeltery.block.ChannelBlock;
import slimeknights.tconstruct.smeltery.block.FaucetBlock;
import slimeknights.tconstruct.smeltery.block.FluidCannonBlock;
import slimeknights.tconstruct.smeltery.block.KnightMetalFluidCannonBlock;
import slimeknights.tconstruct.smeltery.block.ProxyTankBlock;
import slimeknights.tconstruct.smeltery.block.RenderingGaugeBlock;
import slimeknights.tconstruct.smeltery.block.SearedLanternBlock;
import slimeknights.tconstruct.smeltery.block.component.ITankBlock;
import slimeknights.tconstruct.smeltery.block.component.RetexturedOrientableSmelteryBlock;
import slimeknights.tconstruct.smeltery.block.component.SearedBlock;
import slimeknights.tconstruct.smeltery.block.component.SearedDrainBlock;
import slimeknights.tconstruct.smeltery.block.component.SearedDuctBlock;
import slimeknights.tconstruct.smeltery.block.component.SearedGlassBlock;
import slimeknights.tconstruct.smeltery.block.component.SearedLadderBlock;
import slimeknights.tconstruct.smeltery.block.component.SearedPillarBlock;
import slimeknights.tconstruct.smeltery.block.component.SearedSoulGlassBlock;
import slimeknights.tconstruct.smeltery.block.component.SearedTankBlock;
import slimeknights.tconstruct.smeltery.block.component.SearedTankBlock.TankType;
import slimeknights.tconstruct.smeltery.block.component.SearedTintedGlassBlock;
import slimeknights.tconstruct.smeltery.block.controller.AlloyerBlock;
import slimeknights.tconstruct.smeltery.block.controller.ControllerBlock;
import slimeknights.tconstruct.smeltery.block.controller.FoundryControllerBlock;
import slimeknights.tconstruct.smeltery.block.controller.HeaterBlock;
import slimeknights.tconstruct.smeltery.block.controller.MelterBlock;
import slimeknights.tconstruct.smeltery.block.controller.SmelteryControllerBlock;
import slimeknights.tconstruct.smeltery.block.entity.CastingBlockEntity;
import slimeknights.tconstruct.smeltery.block.entity.CastingTankBlockEntity;
import slimeknights.tconstruct.smeltery.block.entity.ChannelBlockEntity;
import slimeknights.tconstruct.smeltery.block.entity.FaucetBlockEntity;
import slimeknights.tconstruct.smeltery.block.entity.FluidCannonBlockEntity;
import slimeknights.tconstruct.smeltery.block.entity.GaugeBlockEntity;
import slimeknights.tconstruct.smeltery.block.entity.HeaterBlockEntity;
import slimeknights.tconstruct.smeltery.block.entity.ITankBlockEntity;
import slimeknights.tconstruct.smeltery.block.entity.LanternBlockEntity;
import slimeknights.tconstruct.smeltery.block.entity.ProxyTankBlockEntity;
import slimeknights.tconstruct.smeltery.block.entity.component.DrainBlockEntity;
import slimeknights.tconstruct.smeltery.block.entity.component.DuctBlockEntity;
import slimeknights.tconstruct.smeltery.block.entity.component.SmelteryComponentBlockEntity;
import slimeknights.tconstruct.smeltery.block.entity.component.SmelteryInputOutputBlockEntity.ChuteBlockEntity;
import slimeknights.tconstruct.smeltery.block.entity.component.SmelteryInputOutputBlockEntity.SmelteryFluidIO;
import slimeknights.tconstruct.smeltery.block.entity.component.TankBlockEntity;
import slimeknights.tconstruct.smeltery.block.entity.controller.AlloyerBlockEntity;
import slimeknights.tconstruct.smeltery.block.entity.controller.FoundryBlockEntity;
import slimeknights.tconstruct.smeltery.block.entity.controller.HeatingStructureBlockEntity;
import slimeknights.tconstruct.smeltery.block.entity.controller.MelterBlockEntity;
import slimeknights.tconstruct.smeltery.block.entity.controller.SmelteryBlockEntity;
import slimeknights.tconstruct.smeltery.item.CopperCanItem;
import slimeknights.tconstruct.smeltery.item.DummyMaterialItem;
import slimeknights.tconstruct.smeltery.item.TankItem;
import slimeknights.tconstruct.smeltery.menu.AlloyerContainerMenu;
import slimeknights.tconstruct.smeltery.menu.HeatingStructureContainerMenu;
import slimeknights.tconstruct.smeltery.menu.MelterContainerMenu;
import slimeknights.tconstruct.smeltery.menu.SingleItemContainerMenu;
import slimeknights.tconstruct.tools.TinkerToolParts;

import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

import static slimeknights.mantle.Mantle.commonResource;

/**
 * Contains logic for the multiblocks in the mod
 */
@SuppressWarnings("unused")
public final class TinkerSmeltery extends TinkerModule {

  /* Bricks */
  /* Crafting related items */
  public static final DeferredBlock<Block> grout = BLOCKS.register("grout", builder(MapColor.COLOR_LIGHT_GRAY, SoundType.SAND).instrument(NoteBlockInstrument.SNARE).strength(3.0f).friction(0.8F), TOOLTIP_BLOCK_ITEM);
  public static final DeferredBlock<Block> netherGrout = BLOCKS.register("nether_grout", builder(MapColor.COLOR_BROWN, SoundType.SOUL_SOIL).instrument(NoteBlockInstrument.SNARE).strength(3.0f).friction(0.8F), TOOLTIP_BLOCK_ITEM);

  // seared blocks
  public static final BuildingBlockObject searedStone, searedPaver;
  public static final WallBuildingBlockObject searedCobble, searedBricks;
  public static final DeferredBlock<Block> searedCrackedBricks, searedFancyBricks, searedTriangleBricks;
  static {
    // use default block item to simplify builders
    BLOCKS.optionalBlockTooltip();

    Properties properties = searedSolidProps(1);
    Function<BlockBehaviour.Properties,Block> searedBuilding = props -> new SearedBlock(props, false);
    searedStone  = BLOCKS.registerBuilding("seared_stone",  properties).block(searedBuilding).build();
    searedCobble = BLOCKS.registerBuilding("seared_cobble", properties).block(searedBuilding).wall();
    searedPaver  = BLOCKS.registerBuilding("seared_paver",  properties).block(searedBuilding).build();
    searedBricks = BLOCKS.registerBuilding("seared_bricks", properties).block(searedBuilding).wall();
    Supplier<Block> searedBlock = () -> new SearedBlock(properties, false);
    searedCrackedBricks  = BLOCKS.register("seared_cracked_bricks", searedBlock);
    searedFancyBricks    = BLOCKS.register("seared_fancy_bricks",   searedBlock);
    searedTriangleBricks = BLOCKS.register("seared_triangle_bricks", searedBlock);
    // restore default block item
    BLOCKS.defaultBlockItem();
  }
  public static final DeferredBlock<Block> searedLamp = BLOCKS.register("seared_lamp", () -> new SearedBlock(searedSolidProps(1).lightLevel(state -> 15), false), TOOLTIP_BLOCK_ITEM);

  // scorched blocks
  public static final DeferredBlock<Block> scorchedStone, polishedScorchedStone, chiseledScorchedBricks;
  public static final FenceBuildingBlockObject scorchedBricks;
  public static final BuildingBlockObject scorchedRoad;
  static {
    // use default block item to simplify builders
    // TODO: synchronize?
    BLOCKS.optionalBlockTooltip();

    Properties properties = scorchedSolidProps(1);
    Supplier<SearedPillarBlock> pillar = () -> new SearedPillarBlock(properties, false);
    scorchedStone          = BLOCKS.register("scorched_stone",           pillar);
    polishedScorchedStone  = BLOCKS.register("polished_scorched_stone",  pillar);
    chiseledScorchedBricks = BLOCKS.register("chiseled_scorched_bricks", () -> new SearedBlock(properties, false));
    Function<BlockBehaviour.Properties, Block> building = props -> new SearedBlock(props, false);
    scorchedBricks = BLOCKS.registerBuilding("scorched_bricks", properties).block(building).fence();
    scorchedRoad   = BLOCKS.registerBuilding("scorched_road",   properties).block(building).build();
    // restore default block item
    BLOCKS.defaultBlockItem();
  }
  public static final DeferredBlock<Block> scorchedLamp = BLOCKS.register("scorched_lamp", () -> new SearedBlock(scorchedSolidProps(1).lightLevel(state -> 15), false), TOOLTIP_BLOCK_ITEM);

  // glass
  public static final DeferredBlock<SearedGlassBlock> searedGlass, scorchedGlass;
  public static final DeferredBlock<ClearGlassPaneBlock> searedGlassPane, scorchedGlassPane;
  public static final DeferredBlock<SearedTintedGlassBlock> searedTintedGlass, scorchedTintedGlass;
  static {
    Properties seared = searedNonSolidProps(SoundType.GLASS);
    searedGlass = BLOCKS.register("seared_glass", () -> new SearedGlassBlock(seared), TOOLTIP_BLOCK_ITEM);
    searedGlassPane = BLOCKS.register("seared_glass_pane", () -> new ClearGlassPaneBlock(seared), TOOLTIP_BLOCK_ITEM);
    searedTintedGlass = BLOCKS.register("seared_tinted_glass", () -> new SearedTintedGlassBlock(seared), TOOLTIP_BLOCK_ITEM);

    Properties scorched = scorchedNonSolidProps(SoundType.GLASS);
    scorchedGlass = BLOCKS.register("scorched_glass", () -> new SearedGlassBlock(scorched), TOOLTIP_BLOCK_ITEM);
    scorchedTintedGlass = BLOCKS.register("scorched_tinted_glass", () -> new SearedTintedGlassBlock(scorched), TOOLTIP_BLOCK_ITEM);
    scorchedGlassPane = BLOCKS.register("scorched_glass_pane", () -> new ClearGlassPaneBlock(scorched), TOOLTIP_BLOCK_ITEM);
  }
  // soul glass
  public static final DeferredBlock<SearedSoulGlassBlock> searedSoulGlass, scorchedSoulGlass;
  public static final DeferredBlock<SoulGlassPaneBlock> searedSoulGlassPane, scorchedSoulGlassPane;
  static {
    Properties seared = searedNonSolidProps(SoundType.GLASS).noCollision().speedFactor(0.1f).isViewBlocking((state, getter, pos, box) -> true);
    searedSoulGlass = BLOCKS.register("seared_soul_glass", () -> new SearedSoulGlassBlock(seared), TOOLTIP_BLOCK_ITEM);
    searedSoulGlassPane = BLOCKS.register("seared_soul_glass_pane", () -> new SoulGlassPaneBlock(seared), TOOLTIP_BLOCK_ITEM);

    Properties scorched = scorchedNonSolidProps(SoundType.GLASS).noCollision().speedFactor(0.1f).isViewBlocking((state, getter, pos, box) -> true);
    scorchedSoulGlass = BLOCKS.register("scorched_soul_glass", () -> new SearedSoulGlassBlock(scorched), TOOLTIP_BLOCK_ITEM);
    scorchedSoulGlassPane = BLOCKS.register("scorched_soul_glass_pane", () -> new SoulGlassPaneBlock(scorched), TOOLTIP_BLOCK_ITEM);
  }

  // peripherals
  public static final DeferredBlock<Block> searedDrain, searedDuct, searedChute;
  public static final DeferredBlock<Block> scorchedDrain, scorchedDuct, scorchedChute;
  static {
    Properties seared = searedSolidProps(2);
    searedDrain = BLOCKS.register("seared_drain", () -> new SearedDrainBlock(seared), TOOLTIP_BLOCK_ITEM);
    searedDuct = BLOCKS.register("seared_duct", () -> new SearedDuctBlock(seared), TOOLTIP_BLOCK_ITEM);
    searedChute = BLOCKS.register("seared_chute", () -> new RetexturedOrientableSmelteryBlock(seared, ChuteBlockEntity::new), TOOLTIP_BLOCK_ITEM);

    Properties scorched = scorchedSolidProps(3);
    scorchedDrain = BLOCKS.register("scorched_drain", () -> new SearedDrainBlock(scorched), TOOLTIP_BLOCK_ITEM);
    scorchedDuct = BLOCKS.register("scorched_duct", () -> new SearedDuctBlock(scorched), TOOLTIP_BLOCK_ITEM);
    scorchedChute = BLOCKS.register("scorched_chute", () -> new RetexturedOrientableSmelteryBlock(scorched, ChuteBlockEntity::new), TOOLTIP_BLOCK_ITEM);
  }

  // non-solid blocks
  public static final DeferredBlock<SearedLadderBlock> searedLadder, scorchedLadder;
  public static final DeferredBlock<FaucetBlock> searedFaucet, scorchedFaucet;
  public static final DeferredBlock<ChannelBlock> searedChannel, scorchedChannel;
  public static final DeferredBlock<CastingBasinBlock> searedBasin, scorchedBasin;
  public static final DeferredBlock<CastingTableBlock> searedTable, scorchedTable;
  public static final DeferredBlock<ProxyTankBlock> scorchedProxyTank;
  static {
    Properties seared = searedNonSolidProps(SoundType.METAL);
    searedLadder = BLOCKS.register("seared_ladder", () -> new SearedLadderBlock(seared), TOOLTIP_BLOCK_ITEM);
    searedFaucet = BLOCKS.register("seared_faucet", () -> new FaucetBlock(seared), TOOLTIP_BLOCK_ITEM);
    searedChannel = BLOCKS.register("seared_channel", () -> new ChannelBlock(seared), TOOLTIP_BLOCK_ITEM);
    searedBasin = BLOCKS.register("seared_basin", () -> new CastingBasinBlock(seared, false), TOOLTIP_BLOCK_ITEM);
    searedTable = BLOCKS.register("seared_table", () -> new CastingTableBlock(seared, false), TOOLTIP_BLOCK_ITEM);

    Properties scorched = scorchedNonSolidProps(SoundType.BASALT);
    scorchedLadder = BLOCKS.register("scorched_ladder", () -> new SearedLadderBlock(scorched), TOOLTIP_BLOCK_ITEM);
    scorchedFaucet = BLOCKS.register("scorched_faucet", () -> new FaucetBlock(scorched), TOOLTIP_BLOCK_ITEM);
    scorchedChannel = BLOCKS.register("scorched_channel", () -> new ChannelBlock(scorched), TOOLTIP_BLOCK_ITEM);
    scorchedBasin = BLOCKS.register("scorched_basin", () -> new CastingBasinBlock(scorched, true), TOOLTIP_BLOCK_ITEM);
    scorchedTable = BLOCKS.register("scorched_table", () -> new CastingTableBlock(scorched, true), TOOLTIP_BLOCK_ITEM);
    scorchedProxyTank = BLOCKS.register("scorched_proxy_tank", () -> new ProxyTankBlock(scorched), TOOLTIP_BLOCK_ITEM);
  }

  // tank
  public static final EnumObject<TankType,Block> searedTank, scorchedTank;
  public static final DeferredBlock<CastingTankBlock> searedCastingTank;
  public static final DeferredBlock<FluidCannonBlock> searedFluidCannon, scorchedFluidCannon, endFluidCannon;
  public static final DeferredBlock<SearedLanternBlock> searedLantern, scorchedLantern;
  static {
    Function<Block, BlockItem> tankItem = b -> new TankItem(b, ITEM_PROPS, true);
    Function<Block, BlockItem> lanternItem = b -> new TankItem(b, ITEM_PROPS, false);
    // seared
    Properties seared = searedNonSolidProps(SoundType.METAL).lightLevel(SearedTankBlock.LIGHT_GETTER);
    searedTank = BLOCKS.registerEnum("seared", SearedTankBlock.TankType.values(), type -> new SearedTankBlock(seared, type.getCapacity(), PushReaction.POPPED), tankItem);
    searedCastingTank = BLOCKS.register("seared_casting_tank", () -> new CastingTankBlock(seared), tankItem);
    searedFluidCannon = BLOCKS.register("seared_fluid_cannon", () -> new FluidCannonBlock(seared, FluidType.BUCKET_VOLUME * 2, 1.0f, 1.1f, 4.5f), tankItem);
    searedLantern = BLOCKS.register("seared_lantern", () -> new SearedLanternBlock(searedNonSolidProps(SoundType.LANTERN).lightLevel(SearedTankBlock.LIGHT_GETTER), FluidValues.LANTERN_CAPACITY), lanternItem);
    // scorched
    Properties scorched = scorchedNonSolidProps(SoundType.BASALT).lightLevel(SearedTankBlock.LIGHT_GETTER);
    scorchedTank = BLOCKS.registerEnum("scorched", SearedTankBlock.TankType.values(), type -> new SearedTankBlock(scorched, type.getCapacity(), PushReaction.POPPED), tankItem);
    scorchedFluidCannon = BLOCKS.register("scorched_fluid_cannon", () -> new FluidCannonBlock(scorched, FluidType.BUCKET_VOLUME * 2, 2.0f, 1.5f, 6.0f), tankItem);
    scorchedLantern = BLOCKS.register("scorched_lantern", () -> new SearedLanternBlock(scorchedNonSolidProps(SoundType.LANTERN).lightLevel(SearedTankBlock.LIGHT_GETTER), FluidValues.LANTERN_CAPACITY), lanternItem);
    // end
    endFluidCannon = BLOCKS.register("end_fluid_cannon", () -> new KnightMetalFluidCannonBlock(seared, FluidType.BUCKET_VOLUME * 4, 1.5f, 3.0f, 3.0f), tankItem);
  }

  // utility
  public static final DeferredBlock<GaugeBlock> copperGauge, obsidianGauge;
  static {
    Properties gaugeProperties = Properties.of().mapColor(MapColor.NONE).pushReaction(PushReaction.POPPED).noCollision().strength(0.5F).noOcclusion().requiresCorrectToolForDrops();
    copperGauge = BLOCKS.register("copper_gauge", () -> new GaugeBlock(gaugeProperties), TOOLTIP_BLOCK_ITEM);
    obsidianGauge = BLOCKS.register("obsidian_gauge", () -> new RenderingGaugeBlock(gaugeProperties), TOOLTIP_BLOCK_ITEM);
  }

  // controllers
  public static final DeferredBlock<SmelteryControllerBlock> smelteryController;
  public static final DeferredBlock<FoundryControllerBlock> foundryController;
  // tiny
  public static final DeferredBlock<MelterBlock> searedMelter;
  public static final DeferredBlock<HeaterBlock> searedHeater;
  public static final DeferredBlock<AlloyerBlock> scorchedAlloyer;
  static {
    Supplier<Properties> seared = () -> builder(MapColor.COLOR_GRAY, SoundType.METAL).instrument(NoteBlockInstrument.BASEDRUM).requiresCorrectToolForDrops().strength(8.0F, 28F).lightLevel(s -> s.getValue(ControllerBlock.ACTIVE) ? 13 : 0);
    Supplier<Properties> scorched = () -> builder(MapColor.TERRACOTTA_BROWN, SoundType.BASALT).instrument(NoteBlockInstrument.BASEDRUM).requiresCorrectToolForDrops().strength(9.0F, 35f).lightLevel(s -> s.getValue(ControllerBlock.ACTIVE) ? 13 : 0);
    smelteryController = BLOCKS.register("smeltery_controller", () -> new SmelteryControllerBlock(seared.get()),  TOOLTIP_BLOCK_ITEM);
    foundryController = BLOCKS.register("foundry_controller", () -> new FoundryControllerBlock(scorched.get()),  TOOLTIP_BLOCK_ITEM);
    // tiny
    searedMelter = BLOCKS.register("seared_melter", () -> new MelterBlock(seared.get().noOcclusion()), TOOLTIP_BLOCK_ITEM);
    searedHeater = BLOCKS.register("seared_heater", () -> new HeaterBlock(seared.get()), TOOLTIP_BLOCK_ITEM);
    scorchedAlloyer = BLOCKS.register("scorched_alloyer", () -> new AlloyerBlock(scorched.get().noOcclusion()), TOOLTIP_BLOCK_ITEM);
  }

  /*
   * Tile entities
   */
  // smeltery
  public static final DeferredBlockEntity<SmelteryComponentBlockEntity> smelteryComponent = BLOCK_ENTITIES.register("smeltery_component", SmelteryComponentBlockEntity::new, set -> {
    // seared
    set.addAll(searedStone.values());
    set.addAll(searedCobble.values());
    set.addAll(searedBricks.values());
    set.addAll(searedPaver.values());
    set.add(searedCrackedBricks.get(), searedFancyBricks.get(), searedTriangleBricks.get(), searedLadder.get(), searedLamp.get(), searedGlass.get(), searedSoulGlass.get(), searedTintedGlass.get());
    // scorched
    set.add(scorchedStone.get(), polishedScorchedStone.get(), chiseledScorchedBricks.get(), scorchedLadder.get(), scorchedLamp.get(), scorchedGlass.get(), scorchedSoulGlass.get(), scorchedTintedGlass.get());
    set.addAll(scorchedBricks.values());
    set.addAll(scorchedRoad.values());
  });
  public static final DeferredBlockEntity<SmelteryFluidIO> drain = BLOCK_ENTITIES.register("drain", DrainBlockEntity::new, set -> set.add(searedDrain.get(), scorchedDrain.get()));
  public static final DeferredBlockEntity<ChuteBlockEntity> chute = BLOCK_ENTITIES.register("chute", ChuteBlockEntity::new, set -> set.add(searedChute.get(), scorchedChute.get()));
  public static final DeferredBlockEntity<DuctBlockEntity> duct = BLOCK_ENTITIES.register("duct", DuctBlockEntity::new, set -> set.add(searedDuct.get(), scorchedDuct.get()));
  public static final DeferredBlockEntity<TankBlockEntity> tank = BLOCK_ENTITIES.register("tank", TankBlockEntity::new, set -> {
    set.addAll(searedTank.values());
    set.addAll(scorchedTank.values());
  });
  public static final DeferredBlockEntity<FluidCannonBlockEntity> fluidCannon = BLOCK_ENTITIES.register("fluid_cannon", FluidCannonBlockEntity::new, set -> set.add(searedFluidCannon.get(), scorchedFluidCannon.get(), endFluidCannon.get()));
  public static final DeferredBlockEntity<LanternBlockEntity> lantern = BLOCK_ENTITIES.register("lantern", LanternBlockEntity::new, set -> set.add(searedLantern.get(), scorchedLantern.get()));
  // controller
  public static final DeferredBlockEntity<MelterBlockEntity> melter = BLOCK_ENTITIES.register("melter", MelterBlockEntity::new, searedMelter);
  public static final DeferredBlockEntity<SmelteryBlockEntity> smeltery = BLOCK_ENTITIES.register("smeltery", SmelteryBlockEntity::new, smelteryController);
  public static final DeferredBlockEntity<FoundryBlockEntity> foundry = BLOCK_ENTITIES.register("foundry", FoundryBlockEntity::new, foundryController);
  public static final DeferredBlockEntity<HeaterBlockEntity> heater = BLOCK_ENTITIES.register("heater", HeaterBlockEntity::new, searedHeater);
  public static final DeferredBlockEntity<AlloyerBlockEntity> alloyer = BLOCK_ENTITIES.register("alloyer", AlloyerBlockEntity::new, scorchedAlloyer);
  // fluid transfer
  public static final DeferredBlockEntity<FaucetBlockEntity> faucet = BLOCK_ENTITIES.register("faucet", FaucetBlockEntity::new, set -> set.add(searedFaucet.get(), scorchedFaucet.get()));
  public static final DeferredBlockEntity<ChannelBlockEntity> channel = BLOCK_ENTITIES.register("channel", ChannelBlockEntity::new, set -> set.add(searedChannel.get(), scorchedChannel.get()));
  public static final DeferredBlockEntity<GaugeBlockEntity> gauge = BLOCK_ENTITIES.register("gauge", GaugeBlockEntity::new, obsidianGauge);
  // casting
  public static final DeferredBlockEntity<CastingBlockEntity> basin = BLOCK_ENTITIES.register("basin", CastingBlockEntity.Basin::new, set -> set.add(searedBasin.get(), scorchedBasin.get()));
  public static final DeferredBlockEntity<CastingBlockEntity> table = BLOCK_ENTITIES.register("table", CastingBlockEntity.Table::new, set -> set.add(searedTable.get(), scorchedTable.get()));
  public static final DeferredBlockEntity<ProxyTankBlockEntity> proxyTank = BLOCK_ENTITIES.register("proxy_tank", ProxyTankBlockEntity::new, scorchedProxyTank);
  // casting tank
  public static final DeferredBlockEntity<CastingTankBlockEntity> castingTank = BLOCK_ENTITIES.register("casting_tank", CastingTankBlockEntity::new, set -> set.add(searedCastingTank.get()));

  /*
   * Items
   */
  public static final DeferredItem<Item> searedBrick = ITEMS.register("seared_brick", ITEM_PROPS);
  public static final DeferredItem<Item> scorchedBrick = ITEMS.register("scorched_brick", ITEM_PROPS);
  public static final DeferredItem<Item> copperCan = ITEMS.register("copper_can", () -> new CopperCanItem(new Item.Properties().stacksTo(16)));

  // casts
  // basic
  public static final DeferredItem<Item> blankSandCast  = ITEMS.register("blank_sand_cast", ITEM_PROPS);
  public static final DeferredItem<Item> blankRedSandCast  = ITEMS.register("blank_red_sand_cast", ITEM_PROPS);
  public static final CastItemObject ingotCast  = ITEMS.registerCast("ingot", ITEM_PROPS);
  public static final CastItemObject nuggetCast = ITEMS.registerCast("nugget", ITEM_PROPS);
  public static final CastItemObject gemCast    = ITEMS.registerCast("gem", ITEM_PROPS);
  public static final CastItemObject rodCast    = ITEMS.registerCast("rod", ITEM_PROPS);
  public static final CastItemObject repairKitCast = ITEMS.registerCast(TinkerToolParts.repairKit, ITEM_PROPS);
  // compatability
  public static final CastItemObject plateCast  = ITEMS.registerCast("plate", ITEM_PROPS);
  public static final CastItemObject gearCast   = ITEMS.registerCast("gear", ITEM_PROPS);
  public static final CastItemObject coinCast   = ITEMS.registerCast("coin", ITEM_PROPS);
  public static final CastItemObject wireCast   = ITEMS.registerCast("wire", ITEM_PROPS);
  // small tool heads
  public static final CastItemObject pickHeadCast = ITEMS.registerCast(TinkerToolParts.pickHead, ITEM_PROPS);
  public static final CastItemObject smallAxeHeadCast = ITEMS.registerCast(TinkerToolParts.smallAxeHead, ITEM_PROPS);
  public static final CastItemObject smallBladeCast = ITEMS.registerCast(TinkerToolParts.smallBlade, ITEM_PROPS);
  public static final CastItemObject adzeHeadCast = ITEMS.registerCast(TinkerToolParts.adzeHead, ITEM_PROPS);
  // large tool heads
  public static final CastItemObject hammerHeadCast   = ITEMS.registerCast(TinkerToolParts.hammerHead, ITEM_PROPS);
  public static final CastItemObject broadBladeCast   = ITEMS.registerCast(TinkerToolParts.broadBlade, ITEM_PROPS);
  public static final CastItemObject broadAxeHeadCast = ITEMS.registerCast(TinkerToolParts.broadAxeHead, ITEM_PROPS);
  public static final CastItemObject largePlateCast  = ITEMS.registerCast(TinkerToolParts.largePlate, ITEM_PROPS);
  // bindings
  public static final CastItemObject toolBindingCast = ITEMS.registerCast(TinkerToolParts.toolBinding, ITEM_PROPS);
  public static final CastItemObject toughBindingCast = ITEMS.registerCast(TinkerToolParts.toughBinding, ITEM_PROPS);
  // tool rods
  public static final CastItemObject toolHandleCast  = ITEMS.registerCast(TinkerToolParts.toolHandle, ITEM_PROPS);
  public static final CastItemObject toughHandleCast = ITEMS.registerCast(TinkerToolParts.toughHandle, ITEM_PROPS);
  // bow
  public static final CastItemObject bowLimbCast = ITEMS.registerCast(TinkerToolParts.bowLimb, ITEM_PROPS);
  public static final CastItemObject bowGripCast = ITEMS.registerCast(TinkerToolParts.bowGrip, ITEM_PROPS);
  public static final DeferredItem<Item> arrowCast = ITEMS.registerFixedTooltip("arrow_cast");
  // armor
  public static final CastItemObject helmetPlatingCast = ITEMS.registerCast("helmet_plating", () -> new PartCastItem(ITEM_PROPS, () -> TinkerToolParts.plating.get(ArmorType.HELMET)));
  public static final CastItemObject chestplatePlatingCast = ITEMS.registerCast("chestplate_plating", () -> new PartCastItem(ITEM_PROPS, () -> TinkerToolParts.plating.get(ArmorType.CHESTPLATE)));
  public static final CastItemObject leggingsPlatingCast = ITEMS.registerCast("leggings_plating", () -> new PartCastItem(ITEM_PROPS, () -> TinkerToolParts.plating.get(ArmorType.LEGGINGS)));
  public static final CastItemObject bootsPlatingCast = ITEMS.registerCast("boots_plating", () -> new PartCastItem(ITEM_PROPS, () -> TinkerToolParts.plating.get(ArmorType.BOOTS)));
  public static final CastItemObject mailleCast = ITEMS.registerCast(TinkerToolParts.maille, ITEM_PROPS);
  // dummy cast creation items
  public static final EnumObject<ArmorType,Item> dummyPlating = ITEMS.registerEnum(ModifiableArmorItem.STANDARD_ARMOR, "plating_dummy", type -> new DummyMaterialItem(ITEM_PROPS));


  /*
   * Inventory
   */
  public static final DeferredMenu<MelterContainerMenu> melterContainer = MENUS.register("melter", MelterContainerMenu::new);
  public static final DeferredMenu<HeatingStructureContainerMenu> smelteryContainer = MENUS.register("smeltery", HeatingStructureContainerMenu::new);
  public static final DeferredMenu<SingleItemContainerMenu> singleItemContainer = MENUS.register("single_item", SingleItemContainerMenu::new);
  public static final DeferredMenu<AlloyerContainerMenu> alloyerContainer = MENUS.register("alloyer", AlloyerContainerMenu::new);


  /** Creates a tank handler for the given capacity */
  private static ICapabilityProvider<ItemStack, Void, IFluidHandlerItem> tankItemFluidHandler(int capacity) {
    return (stack, context) -> new StackedItemFluidTank(stack, capacity, 16);
  }

  /** Creates a tank handler for the given capacity */
  private static void registerTankItemCapability(RegisterCapabilitiesEvent event, DeferredBlock<? extends ITankBlock> tank) {
    event.registerItem(Capabilities.FluidHandler.ITEM, tankItemFluidHandler(tank.get().getCapacity()), tank);
  }

  @SubscribeEvent
  void registerCapabilities(RegisterCapabilitiesEvent event) {
    event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, channel.get(), ChannelBlockEntity::getFluidHandler);

    // tank block entities
    ICapabilityProvider<ITankBlockEntity, Direction, IFluidHandler> tankFluid = (be, side) -> be.getTank();
    event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, tank.get(), tankFluid);
    event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, lantern.get(), tankFluid);
    event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, fluidCannon.get(), tankFluid);
    event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, castingTank.get(), tankFluid);
    event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, melter.get(), tankFluid);
    event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, alloyer.get(), tankFluid);
    // tank inventories
    ICapabilityProvider<ITankBlockEntity.ITankInventoryBlockEntity, Direction, IItemHandler> tankInventory = (be, side) -> be.getItemHandler();
    event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, fluidCannon.get(), tankInventory);
    event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, castingTank.get(), tankInventory);
    event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, melter.get(), tankInventory);
    // proxy tank uses its own getter
    event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, proxyTank.get(), (be, side) -> be.getItemTank());
    event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, proxyTank.get(), (be, side) -> be.getItemTank());
    // casting table has two getters
    ICapabilityProvider<CastingBlockEntity, Direction, IItemHandler> castingInventory = (be, side) -> be.getItemHandler();
    event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, table.get(), castingInventory);
    event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, basin.get(), castingInventory);
    ICapabilityProvider<CastingBlockEntity, Direction, IFluidHandler> castingTank = (be, side) -> be.getTank();
    event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, table.get(), castingTank);
    event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, basin.get(), castingTank);
    // heater is just items
    event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, heater.get(), (be, side) -> be.getItemHandler());
    // smeltery and foundry only expose their item handlers
    ICapabilityProvider<HeatingStructureBlockEntity, Direction, IItemHandler> smelteryInventory = (be, side) -> be.getMeltingInventory();
    event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, smeltery.get(), smelteryInventory);
    event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, foundry.get(), smelteryInventory);
    // drains, ducts and chutes pass on their master's handlers; a duct also holds its filter item
    event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, drain.get(), (be, side) -> be.getHandler());
    event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, duct.get(), (be, side) -> be.getHandler());
    event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, duct.get(), (be, side) -> be.getItemHandler());
    event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, chute.get(), (be, side) -> be.getHandler());

    // tank items
    event.registerItem(Capabilities.FluidHandler.ITEM, (stack, context) -> new FixedItemFluidHandler(stack, FluidValues.INGOT), copperCan.get());
    for (TankType type : TankType.values()) {
      int capacity = type.getCapacity();
      ICapabilityProvider<ItemStack, Void, IFluidHandlerItem> tankHandler = (stack, context) -> new StackedItemFluidTank(stack, capacity, 16);
      event.registerItem(Capabilities.FluidHandler.ITEM, tankHandler, searedTank.get(type), scorchedTank.get(type));
    }
    event.registerItem(Capabilities.FluidHandler.ITEM, tankItemFluidHandler(FluidValues.LANTERN_CAPACITY), searedLantern, scorchedLantern);
    // special tanks
    registerTankItemCapability(event, searedCastingTank);
    registerTankItemCapability(event, searedFluidCannon);
    registerTankItemCapability(event, scorchedFluidCannon);
    registerTankItemCapability(event, endFluidCannon);
  }

  @SubscribeEvent
  void commonSetup(FMLCommonSetupEvent event) {
    event.enqueueWork(() -> {
      Consumer<Block> dispenserBehavior = block -> DispenserBlock.registerBehavior(block.asItem(), PlaceBlockDispenserBehavior.INSTANCE);
      searedTank.forEach(dispenserBehavior);
      scorchedTank.forEach(dispenserBehavior);
    });
  }


  /** Adds all relevant items to the creative tab */
  @Internal
  public static void addTabItems(ItemDisplayParameters itemDisplayParameters, Output output) {
    // crafting materials
    output.accept(grout);
    output.accept(searedBrick);
    output.accept(netherGrout);
    output.accept(scorchedBrick);
    output.accept(copperCan);

    // controllers
    output.accept(searedMelter);
    output.accept(searedHeater);
    output.accept(scorchedAlloyer);
    output.accept(smelteryController);
    output.accept(foundryController);

    // IO blocks
    output.accept(searedDrain);
    output.accept(searedDuct);
    output.accept(searedChute);
    output.accept(scorchedDrain);
    output.accept(scorchedDuct);
    output.accept(scorchedChute);

    // tanks
    output.accept(copperGauge);
    output.accept(obsidianGauge);
    accept(output, searedTank);
    // toss in some pre filled fuel tanks
    output.accept(TankItem.fillTank(searedTank, TankType.FUEL_TANK, Fluids.LAVA));
    output.accept(TankItem.fillTank(searedTank, TankType.FUEL_TANK, TinkerFluids.blazingBlood.get()));
    output.accept(searedLantern);
    accept(output, scorchedTank);
    output.accept(TankItem.fillTank(scorchedTank, TankType.FUEL_TANK, Fluids.LAVA));
    output.accept(TankItem.fillTank(scorchedTank, TankType.FUEL_TANK, TinkerFluids.blazingBlood.get()));
    output.accept(scorchedLantern);

    // fluid transfer
    output.accept(searedFaucet);
    output.accept(scorchedFaucet);
    output.accept(searedChannel);
    output.accept(scorchedChannel);
    // casting
    output.accept(searedTable);
    output.accept(scorchedTable);
    output.accept(TinkerCommons.goldBars, TabVisibility.PARENT_TAB_ONLY);
    output.accept(searedBasin);
    output.accept(scorchedBasin);
    output.accept(TinkerCommons.goldPlatform, TabVisibility.PARENT_TAB_ONLY);
    output.accept(searedCastingTank);
    output.accept(scorchedProxyTank);

    // cannons
    output.accept(searedFluidCannon);
    output.accept(scorchedFluidCannon);
    output.accept(endFluidCannon);

    // seared blocks
    accept(output, searedBricks);
    accept(output, searedStone);
    output.accept(searedCrackedBricks);
    output.accept(searedFancyBricks);
    output.accept(searedTriangleBricks);
    accept(output, searedCobble);
    accept(output, searedPaver);
    output.accept(searedLamp);
    output.accept(searedLadder);
    output.accept(searedGlass);
    output.accept(searedTintedGlass);
    output.accept(searedSoulGlass);
    output.accept(searedGlassPane);
    output.accept(searedSoulGlassPane);

    // scorched blocks
    accept(output, scorchedBricks);
    output.accept(chiseledScorchedBricks);
    output.accept(scorchedStone);
    output.accept(polishedScorchedStone);
    accept(output, scorchedRoad);
    output.accept(scorchedLamp);
    output.accept(scorchedLadder);
    output.accept(scorchedGlass);
    output.accept(scorchedTintedGlass);
    output.accept(scorchedSoulGlass);
    output.accept(scorchedGlassPane);
    output.accept(scorchedSoulGlassPane);

    // casts
    addCasts(output, CastItemObject::get);
    // the arrow cast only comes in gold, so it is listed once and not with every kind of cast
    output.accept(arrowCast);
    output.accept(blankSandCast);
    addCasts(output, CastItemObject::getSand);
    output.accept(blankRedSandCast);
    addCasts(output, CastItemObject::getRedSand);
    // dummy parts are in tool parts creative tab

    // buckets
    TinkerFluids.addTabItems(itemDisplayParameters, output);
  }

  /** Adds all relevant items to the variants creative tab. */
  @Internal
  public static void addTableVariants(ItemDisplayParameters itemDisplayParameters, CreativeModeTab.Output output) {
    // additional texture variants of controllers, drains, and ducts
    Predicate<ItemStack> variant = stack -> {
      output.accept(stack);
      return false;
    };
    RetexturedHelper.addTagVariants(variant, smelteryController, TinkerTags.BlockItems.SMELTERY_BRICKS.item());
    RetexturedHelper.addTagVariants(variant, searedDrain, TinkerTags.BlockItems.SMELTERY_BRICKS.item());
    RetexturedHelper.addTagVariants(variant, searedDuct, TinkerTags.BlockItems.SMELTERY_BRICKS.item());
    RetexturedHelper.addTagVariants(variant, searedChute, TinkerTags.BlockItems.SMELTERY_BRICKS.item());
    RetexturedHelper.addTagVariants(variant, foundryController, TinkerTags.BlockItems.FOUNDRY_BRICKS.item());
    RetexturedHelper.addTagVariants(variant, scorchedDrain, TinkerTags.BlockItems.FOUNDRY_BRICKS.item());
    RetexturedHelper.addTagVariants(variant, scorchedDuct, TinkerTags.BlockItems.FOUNDRY_BRICKS.item());
    RetexturedHelper.addTagVariants(variant, scorchedChute, TinkerTags.BlockItems.FOUNDRY_BRICKS.item());
  }

  /** Adds adds all casts of the given type to the tab */
  private static void addCasts(CreativeModeTab.Output output, Function<CastItemObject,ItemLike> getter) {
    // common casts
    accept(output, getter, ingotCast);
    accept(output, getter, nuggetCast);
    accept(output, getter, gemCast);
    accept(output, getter, rodCast);
    accept(output, getter, repairKitCast);
    // compat casts
    acceptIfTag(output, getter, plateCast);
    acceptIfTag(output, getter, gearCast);
    acceptIfTag(output, getter, coinCast);
    acceptIfTag(output, getter, wireCast);
    // small heads
    accept(output, getter, pickHeadCast);
    accept(output, getter, smallAxeHeadCast);
    accept(output, getter, smallBladeCast);
    accept(output, getter, adzeHeadCast);
    // large heads
    accept(output, getter, hammerHeadCast);
    accept(output, getter, broadAxeHeadCast);
    accept(output, getter, broadBladeCast);
    accept(output, getter, largePlateCast);
    // binding and rods
    accept(output, getter, toolHandleCast);
    accept(output, getter, toolBindingCast);
    accept(output, getter, toughHandleCast);
    accept(output, getter, toughBindingCast);
    // ranged
    accept(output, getter, bowLimbCast);
    accept(output, getter, bowGripCast);
    // no binding cast
    // armor
    accept(output, getter, helmetPlatingCast);
    accept(output, getter, chestplatePlatingCast);
    accept(output, getter, leggingsPlatingCast);
    accept(output, getter, bootsPlatingCast);
    accept(output, getter, mailleCast);
  }

  /** Adds a cast to the tab */
  private static void accept(CreativeModeTab.Output output, Function<CastItemObject,ItemLike> getter, CastItemObject cast) {
    output.accept(getter.apply(cast));
  }

  /** Adds a cast to the tab */
  private static void acceptIfTag(CreativeModeTab.Output output, Function<CastItemObject,ItemLike> getter, CastItemObject cast) {
    acceptIfTag(output, getter.apply(cast), TagKey.create(Registries.ITEM, commonResource(cast.getName().getPath() + "s")));
  }


  // properties

  /** Properties for smeltery or foundry blocks. */
  private static Properties structureProps(MapColor color, SoundType sound) {
    return builder(color, sound).instrument(NoteBlockInstrument.BASEDRUM).requiresCorrectToolForDrops().isValidSpawn(SearedBlock.VALID_SPAWN);
  }

  /** Properties for transparent smeltery or foundry blocks, such as glass. */
  private static Properties structureNonSolid(MapColor color, SoundType sound) {
    return structureProps(color, sound).isValidSpawn(Blocks::never).isRedstoneConductor(NEVER).isSuffocating(NEVER).isViewBlocking((state, level, pos, box) -> false).noOcclusion().forceSolidOn();
  }

  /** Properties for an opaque seared block, such as bricks. */
  private static Properties searedSolidProps(int factor) {
    return structureProps(MapColor.COLOR_GRAY, SoundType.METAL).strength(3.0F * factor, 9.0F * factor);
  }

  /** Properties for a transparent seared block, such as glass. */
  private static Properties searedNonSolidProps(SoundType sound) {
    return structureNonSolid(MapColor.COLOR_GRAY, sound).strength(3.0F, 9.0F);
  }

  /** Properties for an opaque seared block, such as bricks. */
  private static Properties scorchedSolidProps(int factor) {
    return structureProps(MapColor.TERRACOTTA_BROWN, SoundType.BASALT).strength(2.5F * factor, 8.0F * factor);
  }

  /** Properties for a transparent seared block, such as glass. */
  private static Properties scorchedNonSolidProps(SoundType sound) {
    return structureNonSolid(MapColor.TERRACOTTA_BROWN, sound).strength(2.5F, 8.0F);
  }
}
