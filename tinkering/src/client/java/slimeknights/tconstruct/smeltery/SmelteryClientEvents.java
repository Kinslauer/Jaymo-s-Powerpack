package slimeknights.tconstruct.smeltery;

import com.jaymostinkering.neo.client.event.RegisterClientReloadListenersEvent;
import net.fabricmc.fabric.api.client.rendering.v1.BlockEntityRendererRegistry;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import slimeknights.mantle.client.render.ChannelFluids;
import slimeknights.mantle.client.render.FaucetFluid;
import slimeknights.tconstruct.smeltery.block.entity.controller.HeatingStructureBlockEntity;
import slimeknights.tconstruct.smeltery.client.render.CastingBlockEntityRenderer;
import slimeknights.tconstruct.smeltery.client.render.ChannelBlockEntityRenderer;
import slimeknights.tconstruct.smeltery.client.render.FaucetBlockEntityRenderer;
import slimeknights.tconstruct.smeltery.client.render.GaugeBlockEntityRenderer;
import slimeknights.tconstruct.smeltery.client.render.HeatingStructureBlockEntityRenderer;
import slimeknights.tconstruct.smeltery.client.render.ProxyTankBlockEntityRenderer;
import slimeknights.tconstruct.smeltery.client.render.TankBlockEntityRenderer;
import slimeknights.tconstruct.smeltery.client.render.TankInventoryBlockEntityRenderer;
import slimeknights.tconstruct.smeltery.client.screen.AlloyerScreen;
import slimeknights.tconstruct.smeltery.client.screen.HeatingStructureScreen;
import slimeknights.tconstruct.smeltery.client.screen.MelterScreen;
import slimeknights.tconstruct.smeltery.client.screen.SingleItemScreenFactory;

/**
 * Client start-up for the smeltery: what is drawn in and on its blocks, and its screens. Tools lying in a melter, on a
 * casting block or in the smeltery show their small form through the display lists' {@code small_tools} flag and the
 * structure renderer, in place of display contexts registered as small.
 */
public class SmelteryClientEvents {
  private SmelteryClientEvents() {}

  /** Runs this module's client start-up */
  public static void init(RegisterClientReloadListenersEvent listeners) {
    FaucetFluid.initialize(listeners);
    ChannelFluids.initialize(listeners);

    BlockEntityRendererRegistry.register(TinkerSmeltery.tank.get(), TankBlockEntityRenderer::new);
    BlockEntityRendererRegistry.register(TinkerSmeltery.fluidCannon.get(), context -> new TankInventoryBlockEntityRenderer<>(context, BlockStateProperties.FACING));
    BlockEntityRendererRegistry.register(TinkerSmeltery.faucet.get(), FaucetBlockEntityRenderer::new);
    BlockEntityRendererRegistry.register(TinkerSmeltery.channel.get(), ChannelBlockEntityRenderer::new);
    BlockEntityRendererRegistry.register(TinkerSmeltery.gauge.get(), GaugeBlockEntityRenderer::new);
    BlockEntityRendererRegistry.register(TinkerSmeltery.table.get(), CastingBlockEntityRenderer::new);
    BlockEntityRendererRegistry.register(TinkerSmeltery.basin.get(), CastingBlockEntityRenderer::new);
    BlockEntityRendererRegistry.register(TinkerSmeltery.proxyTank.get(), ProxyTankBlockEntityRenderer::new);
    BlockEntityRendererRegistry.register(TinkerSmeltery.melter.get(), context -> new TankInventoryBlockEntityRenderer<>(context, BlockStateProperties.HORIZONTAL_FACING));
    BlockEntityRendererRegistry.register(TinkerSmeltery.alloyer.get(), TankBlockEntityRenderer::new);
    BlockEntityRendererProvider<HeatingStructureBlockEntity, HeatingStructureBlockEntityRenderer.State> structureRenderer = HeatingStructureBlockEntityRenderer::new;
    BlockEntityRendererRegistry.register(TinkerSmeltery.smeltery.get(), structureRenderer);
    BlockEntityRendererRegistry.register(TinkerSmeltery.foundry.get(), structureRenderer);
    BlockEntityRendererRegistry.register(TinkerSmeltery.castingTank.get(), context -> new TankInventoryBlockEntityRenderer<>(context, BlockStateProperties.HORIZONTAL_FACING));

    MenuScreens.register(TinkerSmeltery.melterContainer.get(), MelterScreen::new);
    MenuScreens.register(TinkerSmeltery.smelteryContainer.get(), HeatingStructureScreen::new);
    MenuScreens.register(TinkerSmeltery.singleItemContainer.get(), new SingleItemScreenFactory());
    MenuScreens.register(TinkerSmeltery.alloyerContainer.get(), AlloyerScreen::new);
  }
}
