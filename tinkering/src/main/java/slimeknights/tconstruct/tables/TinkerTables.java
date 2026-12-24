package slimeknights.tconstruct.tables;

import net.minecraft.core.Direction;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTab.ItemDisplayParameters;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import com.jaymostinkering.neo.bus.SubscribeEvent;
import com.jaymostinkering.neo.fml.event.lifecycle.FMLCommonSetupEvent;
import com.jaymostinkering.neo.capabilities.Capabilities;
import com.jaymostinkering.neo.capabilities.ICapabilityProvider;
import com.jaymostinkering.neo.capabilities.RegisterCapabilitiesEvent;
import com.jaymostinkering.neo.items.IItemHandler;
import com.jaymostinkering.neo.registries.DeferredBlock;
import com.jaymostinkering.neo.registries.DeferredItem;
import org.jetbrains.annotations.ApiStatus.Internal;
import slimeknights.mantle.block.entity.InventoryBlockEntity;
import slimeknights.mantle.registration.holder.DeferredBlockEntity;
import slimeknights.mantle.registration.holder.DeferredMenu;
import slimeknights.mantle.util.RetexturedHelper;
import slimeknights.tconstruct.common.TinkerModule;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.library.tools.layout.StationSlotLayoutLoader;
import slimeknights.tconstruct.library.tools.part.IMaterialItem;
import slimeknights.tconstruct.shared.block.TableBlock;
import slimeknights.tconstruct.smeltery.TinkerSmeltery;
import slimeknights.tconstruct.tables.block.ChestBlock;
import slimeknights.tconstruct.tables.block.CraftingStationBlock;
import slimeknights.tconstruct.tables.block.GenericTableBlock;
import slimeknights.tconstruct.tables.block.ScorchedAnvilBlock;
import slimeknights.tconstruct.tables.block.TinkerStationBlock;
import slimeknights.tconstruct.tables.block.TinkersAnvilBlock;
import slimeknights.tconstruct.tables.block.TinkersChestBlock;
import slimeknights.tconstruct.tables.block.entity.chest.AbstractChestBlockEntity;
import slimeknights.tconstruct.tables.block.entity.chest.CastChestBlockEntity;
import slimeknights.tconstruct.tables.block.entity.chest.PartChestBlockEntity;
import slimeknights.tconstruct.tables.block.entity.chest.TinkersChestBlockEntity;
import slimeknights.tconstruct.tables.block.entity.table.CraftingStationBlockEntity;
import slimeknights.tconstruct.tables.block.entity.table.ModifierWorktableBlockEntity;
import slimeknights.tconstruct.tables.block.entity.table.PartBuilderBlockEntity;
import slimeknights.tconstruct.tables.block.entity.table.TinkerStationBlockEntity;
import slimeknights.tconstruct.tables.item.AnvilBlockItem;
import slimeknights.tconstruct.tables.menu.CraftingStationContainerMenu;
import slimeknights.tconstruct.tables.menu.ModifierWorktableContainerMenu;
import slimeknights.tconstruct.tables.menu.PartBuilderContainerMenu;
import slimeknights.tconstruct.tables.menu.TinkerChestContainerMenu;
import slimeknights.tconstruct.tables.menu.TinkerStationContainerMenu;
import slimeknights.tconstruct.tools.TinkerToolParts;

import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Handles all the table for tool creation
 */
@SuppressWarnings("unused")
public final class TinkerTables extends TinkerModule {
  /*
   * Blocks
   */
  public static final DeferredBlock<TableBlock> craftingStation, tinkerStation, partBuilder, tinkersChest, partChest;
  static {
    Block.Properties WOOD_TABLE = builder(MapColor.WOOD, SoundType.WOOD).instrument(NoteBlockInstrument.BASS).strength(1.0F, 5.0F).noOcclusion();
    craftingStation = BLOCKS.register("crafting_station", () -> new CraftingStationBlock(WOOD_TABLE));
    tinkerStation = BLOCKS.register("tinker_station", () -> new TinkerStationBlock(WOOD_TABLE, 4));
    partBuilder = BLOCKS.register("part_builder", () -> new GenericTableBlock(WOOD_TABLE, PartBuilderBlockEntity::new));
    tinkersChest = BLOCKS.register("tinkers_chest", () -> new TinkersChestBlock(WOOD_TABLE, TinkersChestBlockEntity::new));
    partChest = BLOCKS.register("part_chest", () -> new ChestBlock(WOOD_TABLE, PartChestBlockEntity::new));
  }

  public static final DeferredBlock<TableBlock> castChest, modifierWorktable;
  static {
    Block.Properties STONE_TABLE = builder(MapColor.COLOR_GRAY, SoundType.METAL).instrument(NoteBlockInstrument.BASEDRUM).requiresCorrectToolForDrops().strength(3.0F, 9.0F).noOcclusion();
    castChest = BLOCKS.register("cast_chest", () -> new ChestBlock(STONE_TABLE, CastChestBlockEntity::new));
    modifierWorktable = BLOCKS.register("modifier_worktable", () -> new GenericTableBlock(STONE_TABLE, ModifierWorktableBlockEntity::new));
  }

  public static final DeferredBlock<TableBlock> tinkersAnvil, scorchedAnvil;
  static {
    Block.Properties METAL_TABLE = builder(MapColor.COLOR_GRAY, SoundType.ANVIL).pushReaction(PushReaction.IMMOVEABLE).requiresCorrectToolForDrops().strength(5.0F, 1200.0F).noOcclusion();
    Function<Block, BlockItem> blockItem = block -> new AnvilBlockItem(block, ITEM_PROPS, TinkerToolParts.fakeStorageBlockItem, TinkerTags.Materials.COMPATABILITY_ALLOYS);
    tinkersAnvil = BLOCKS.register("tinkers_anvil", () -> new TinkersAnvilBlock(METAL_TABLE, 6), blockItem);
    scorchedAnvil = BLOCKS.register("scorched_anvil", () -> new ScorchedAnvilBlock(METAL_TABLE, 6), blockItem);
  }
  /*
   * Items
   */
  public static final DeferredItem<Item> pattern = ITEMS.register("pattern", ITEM_PROPS);

  /*
   * Block entites
   */
  public static final DeferredBlockEntity<CraftingStationBlockEntity> craftingStationTile = BLOCK_ENTITIES.register("crafting_station", CraftingStationBlockEntity::new, craftingStation);
  public static final DeferredBlockEntity<TinkerStationBlockEntity> tinkerStationTile = BLOCK_ENTITIES.register("tinker_station", TinkerStationBlockEntity::new, builder ->
    builder.add(tinkerStation.get(), tinkersAnvil.get(), scorchedAnvil.get()));
  public static final DeferredBlockEntity<PartBuilderBlockEntity> partBuilderTile = BLOCK_ENTITIES.register("part_builder", PartBuilderBlockEntity::new, partBuilder);
  public static final DeferredBlockEntity<ModifierWorktableBlockEntity> modifierWorktableTile = BLOCK_ENTITIES.register("modifier_worktable", ModifierWorktableBlockEntity::new, modifierWorktable);
  // legacy name as tile entities cannot be remapped
  public static final DeferredBlockEntity<TinkersChestBlockEntity> tinkersChestTile = BLOCK_ENTITIES.register("modifier_chest", TinkersChestBlockEntity::new, tinkersChest);
  public static final DeferredBlockEntity<PartChestBlockEntity> partChestTile = BLOCK_ENTITIES.register("part_chest", PartChestBlockEntity::new, partChest);
  public static final DeferredBlockEntity<CastChestBlockEntity> castChestTile = BLOCK_ENTITIES.register("cast_chest", CastChestBlockEntity::new, castChest);

  /*
   * Menus
   */
  public static final DeferredMenu<CraftingStationContainerMenu> craftingStationContainer = MENUS.register("crafting_station", CraftingStationContainerMenu::new);
  public static final DeferredMenu<TinkerStationContainerMenu> tinkerStationContainer = MENUS.register("tinker_station", TinkerStationContainerMenu::new);
  public static final DeferredMenu<PartBuilderContainerMenu> partBuilderContainer = MENUS.register("part_builder", PartBuilderContainerMenu::new);
  public static final DeferredMenu<ModifierWorktableContainerMenu> modifierWorktableContainer = MENUS.register("modifier_worktable", ModifierWorktableContainerMenu::new);
  public static final DeferredMenu<TinkerChestContainerMenu> tinkerChestContainer = MENUS.register("tinker_chest", TinkerChestContainerMenu::new);


  @SubscribeEvent
  void registerCapabilities(RegisterCapabilitiesEvent event) {
    ICapabilityProvider<InventoryBlockEntity, Direction, IItemHandler> inventoryBlock = (be, side) -> be.getItemHandler();
    event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, craftingStationTile.get(), inventoryBlock);
    event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, tinkerStationTile.get(), inventoryBlock);
    event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, partBuilderTile.get(), inventoryBlock);
    event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, modifierWorktableTile.get(), inventoryBlock);
    ICapabilityProvider<AbstractChestBlockEntity, Direction, IItemHandler> chestBlock = (be, side) -> be.getItemHandler();
    event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, partChestTile.get(), chestBlock);
    event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, castChestTile.get(), chestBlock);
    event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, tinkersChestTile.get(), chestBlock);
  }

  @SubscribeEvent
  void commonSetup(final FMLCommonSetupEvent event) {
    event.enqueueWork(() -> {
      StationSlotLayoutLoader loader = StationSlotLayoutLoader.getInstance();
      loader.registerRequiredLayout(tinkerStation.getId());
      loader.registerRequiredLayout(tinkersAnvil.getId());
      loader.registerRequiredLayout(scorchedAnvil.getId());
    });
  }


  /** Adds all relevant items to the creative tab, called in the general tab */
  @Internal
  public static void addTabItems(ItemDisplayParameters itemDisplayParameters, CreativeModeTab.Output output) {
    // add one of each standard table
    output.accept(craftingStation);
    output.accept(partBuilder);
    output.accept(tinkerStation);
    output.accept(tinkersAnvil);
    output.accept(scorchedAnvil);
    output.accept(modifierWorktable);

    // chests, have less variants so go first
    output.accept(tinkersChest);
    output.accept(partChest);
    output.accept(castChest);

    // pattern last, so its below the nice row of 9
    output.accept(pattern);
  }

  /** Adds all relevant items to the variants creative tab. */
  @Internal
  public static void addTableVariants(ItemDisplayParameters itemDisplayParameters, CreativeModeTab.Output output) {
    // put anvil variants first as they are not in another tab and have the least variants
    Consumer<ItemStack> consumer = unique(output);
    ((IMaterialItem) tinkersAnvil.asItem()).addVariants(consumer, "");
    ((IMaterialItem) scorchedAnvil.asItem()).addVariants(consumer, "");

    // table variants at the end as there may be a lot
    Predicate<ItemStack> variants = stack -> {
      consumer.accept(stack);
      return false;
    };
    // wooden tables
    RetexturedHelper.addTagVariants(variants, craftingStation, ItemTags.LOGS);
    RetexturedHelper.addTagVariants(variants, partBuilder, ItemTags.PLANKS);
    RetexturedHelper.addTagVariants(variants, tinkerStation, ItemTags.PLANKS);
    // stone tables
    RetexturedHelper.addTagVariants(variants, modifierWorktable, TinkerTags.BlockItems.WORKSTATION_ROCK.item());
    // end with smeltery controller and drain variants
    TinkerSmeltery.addTableVariants(itemDisplayParameters, output);
  }
}
