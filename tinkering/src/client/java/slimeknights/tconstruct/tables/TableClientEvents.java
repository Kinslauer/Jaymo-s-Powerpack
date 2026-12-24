package slimeknights.tconstruct.tables;

import net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.BlockEntityRendererRegistry;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import slimeknights.mantle.client.render.InventoryBlockEntityRenderer;
import slimeknights.tconstruct.tables.block.entity.chest.TinkersChestBlockEntity;
import slimeknights.tconstruct.shared.block.entity.TableBlockEntity;
import slimeknights.tconstruct.tables.client.inventory.CraftingStationScreen;
import slimeknights.tconstruct.tables.client.inventory.ModifierWorktableScreen;
import slimeknights.tconstruct.tables.client.inventory.PartBuilderScreen;
import slimeknights.tconstruct.tables.client.inventory.TinkerChestScreen;
import slimeknights.tconstruct.tables.client.inventory.TinkerStationScreen;

import java.util.List;

/** Client start-up for the tables: the items shown lying on them, their screens and the tinkers' chest dye colour */
public class TableClientEvents {
  private TableClientEvents() {}

  /** Tints the tinkers' chest by the colour its block entity holds. The item form is tinted by its item definition. */
  private static final BlockTintSource CHEST_TINT = new BlockTintSource() {
    @Override
    public int color(BlockState state) {
      return 0xFF000000 | TinkersChestBlockEntity.DEFAULT_COLOR;
    }

    @Override
    public int colorInWorld(BlockState state, BlockAndTintGetter level, BlockPos pos) {
      if (level.getBlockEntity(pos) instanceof TinkersChestBlockEntity chest) {
        return 0xFF000000 | chest.getColor();
      }
      return color(state);
    }
  };

  /** Runs this module's client start-up */
  public static void init() {
    BlockEntityRendererProvider<TableBlockEntity, InventoryBlockEntityRenderer.State> tableRenderer = InventoryBlockEntityRenderer::new;
    BlockEntityRendererRegistry.register(TinkerTables.craftingStationTile.get(), tableRenderer);
    BlockEntityRendererRegistry.register(TinkerTables.tinkerStationTile.get(), tableRenderer);
    BlockEntityRendererRegistry.register(TinkerTables.modifierWorktableTile.get(), tableRenderer);
    BlockEntityRendererRegistry.register(TinkerTables.partBuilderTile.get(), tableRenderer);

    MenuScreens.register(TinkerTables.craftingStationContainer.get(), CraftingStationScreen::new);
    MenuScreens.register(TinkerTables.tinkerStationContainer.get(), TinkerStationScreen::new);
    MenuScreens.register(TinkerTables.partBuilderContainer.get(), PartBuilderScreen::new);
    MenuScreens.register(TinkerTables.modifierWorktableContainer.get(), ModifierWorktableScreen::new);
    MenuScreens.register(TinkerTables.tinkerChestContainer.get(), TinkerChestScreen::new);

    BlockColorRegistry.register(List.of(CHEST_TINT), TinkerTables.tinkersChest.get());
  }
}
