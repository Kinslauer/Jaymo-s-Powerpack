package slimeknights.mantle.client;

import com.jaymostinkering.neo.capabilities.Capabilities;
import com.jaymostinkering.neo.client.event.RegisterClientReloadListenersEvent;
import com.jaymostinkering.neo.client.extensions.common.ClientFluidHooks;
import com.jaymostinkering.neo.client.extensions.common.RegisterClientExtensionsEvent;
import com.jaymostinkering.neo.fluids.FluidStack;
import com.jaymostinkering.neo.fluids.FluidType;
import com.jaymostinkering.neo.fluids.capability.IFluidHandler;
import net.fabricmc.fabric.api.client.rendering.v1.PictureInPictureRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.ChatFormatting;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.item.ItemModels;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import slimeknights.mantle.Mantle;
import slimeknights.mantle.block.GaugeBlock;
import slimeknights.mantle.client.book.BookLoader;
import slimeknights.mantle.client.book.repository.FileRepository;
import slimeknights.mantle.client.book.structure.StructureRenderer;
import slimeknights.mantle.client.model.FluidContainerModel;
import slimeknights.mantle.client.model.RetexturedModel;
import slimeknights.mantle.client.model.connected.ConnectedModel;
import slimeknights.mantle.client.model.TextureColorHelper;
import slimeknights.mantle.client.model.util.MantleItemLayerModel;
import slimeknights.mantle.client.model.util.ModelHelper;
import slimeknights.mantle.client.render.FluidModel;
import slimeknights.mantle.client.render.RenderItem;
import slimeknights.mantle.command.client.MantleClientCommand;
import slimeknights.mantle.datagen.MantleTags;
import slimeknights.mantle.fluid.MantleFluids;
import slimeknights.mantle.fluid.texture.ClientPotionFluidType;
import slimeknights.mantle.fluid.texture.ClientTextureFluidType;
import slimeknights.mantle.fluid.texture.FluidTextureManager;
import slimeknights.mantle.fluid.tooltip.FluidTooltipHandler;
import slimeknights.mantle.registration.object.FluidObject;
import slimeknights.mantle.util.OffhandCooldownTracker;

import java.util.ArrayList;
import java.util.List;

/**
 * Mantle's client start-up, called from the client entrypoint after Mantle's common start-up. On NeoForge this was a
 * set of event listeners; here each step calls Fabric directly:
 * <ul>
 *   <li>reload listeners, books, client commands and the heart renderer;</li>
 *   <li>fluid looks (textures, tint, camera overlay and fog), which also give the world its fluid models;</li>
 *   <li>the offhand attack indicator and gauge tooltip as HUD elements;</li>
 *   <li>the book structure picture renderer.</li>
 * </ul>
 * Not carried over: wood sign materials (26.3 finds sign textures from the wood type's name), the potion bucket tint
 * (now in its item asset), the custom model loaders that no block uses yet and datagen.
 */
public class ClientEvents {
  private ClientEvents() {}

  /** Runs Mantle's client start-up */
  public static void init() {
    registerListeners(new RegisterClientReloadListenersEvent());
    registerModels();
    registerClientExtensions(new RegisterClientExtensionsEvent());
    ClientFluidHooks.init();
    clientSetup();
    HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, Mantle.getResource("offhand_crosshair_indicator"), (graphics, delta) -> renderOffhandAttackIndicator(graphics, delta, false));
    HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR, Mantle.getResource("offhand_hotbar_indicator"), (graphics, delta) -> renderOffhandAttackIndicator(graphics, delta, true));
    HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, Mantle.getResource("gauge_tooltip"), ClientEvents::renderGaugeTooltip);
    PictureInPictureRendererRegistry.register(context -> new StructureRenderer());
  }

  /** Registers Mantle's item model types and block state model types */
  static void registerModels() {
    ItemModels.ID_MAPPER.put(MantleItemLayerModel.ID, MantleItemLayerModel.Unbaked.MAP_CODEC);
    ItemModels.ID_MAPPER.put(FluidContainerModel.ID, FluidContainerModel.Unbaked.MAP_CODEC);
    ItemModels.ID_MAPPER.put(RetexturedModel.ID, RetexturedModel.Item.Unbaked.MAP_CODEC);
    RetexturedModel.register();
    ConnectedModel.register();
  }

  static void registerListeners(RegisterClientReloadListenersEvent event) {
    event.registerReloadListener(ModelHelper.LISTENER);
    event.registerReloadListener(new BookLoader());
    ResourceColorManager.init(event);
    FluidTooltipHandler.init(event);
    FluidTextureManager.init(event);
    event.registerReloadListener(FluidModel.REGISTRY);
    event.registerReloadListener(RenderItem.REGISTRY);
    event.registerReloadListener(TextureColorHelper.RELOAD_LISTENER);
  }

  static void clientSetup() {
    BookLoader.registerBook(Mantle.getResource("test"), new FileRepository(Mantle.getResource("books/test")));
    MantleClientCommand.init();
    new ExtraHeartRenderHandler().register();

    if (MantleFluids.honey.isBound()) {
      ClientFluidHooks.setTranslucent(MantleFluids.honey.getStill());
      ClientFluidHooks.setTranslucent(MantleFluids.honey.getFlowing());
    }
  }

  /** Registers the texture extension for the given fluid */
  private static void textureExtension(RegisterClientExtensionsEvent event, FluidObject<?> fluid) {
    if (fluid.isBound()) {
      FluidType type = fluid.getType();
      event.registerFluidType(new ClientTextureFluidType(type), type);
    }
  }

  static void registerClientExtensions(RegisterClientExtensionsEvent event) {
    if (MantleFluids.potion.isBound()) {
      FluidType type = MantleFluids.potion.getType();
      event.registerFluidType(new ClientPotionFluidType(type), type);
    }
    textureExtension(event, MantleFluids.powderSnow);
    textureExtension(event, MantleFluids.honey);
    textureExtension(event, MantleFluids.beetrootSoup);
    textureExtension(event, MantleFluids.mushroomStew);
    textureExtension(event, MantleFluids.rabbitStew);
  }

  /**
   * Renders the offhand attack indicator. Based on the game's Hud crosshair and hotbar attack indicators
   * @param isHotbar  True when drawn after the hotbar, false when drawn after the crosshair
   */
  static void renderOffhandAttackIndicator(GuiGraphicsExtractor graphics, DeltaTracker delta, boolean isHotbar) {
    // must have a player, not be in spectator, and have the indicator enabled
    Minecraft minecraft = Minecraft.getInstance();
    Options settings = minecraft.options;
    AttackIndicatorStatus indicator = settings.attackIndicator().get();
    if (minecraft.gui.hud.isHidden() || minecraft.player == null || minecraft.gameMode == null || minecraft.gameMode.getPlayerMode() == GameType.SPECTATOR || indicator == AttackIndicatorStatus.OFF) {
      return;
    }

    // fetch the current cooldown
    OffhandCooldownTracker tracker = OffhandCooldownTracker.get(minecraft.player);
    float cooldown = tracker.getCooldown();
    if (cooldown >= 1.0f) {
      return;
    }

    // show attack indicator
    switch (indicator) {
      case CROSSHAIR:
        if (!isHotbar && minecraft.options.getCameraType().isFirstPerson() && !minecraft.debugEntries.isCurrentlyEnabled(DebugScreenEntries.THREE_DIMENSIONAL_CROSSHAIR)) {
          // mostly cloned from vanilla attack indicator, but above the crosshair
          int scaledHeight = graphics.guiHeight();
          // integer division makes this a pain to line up, there might be a simplier version of this formula, but I cannot think of one
          int y = (scaledHeight / 2) - 14 + (2 * (scaledHeight % 2));
          int x = graphics.guiWidth() / 2 - 8;
          int width = (int)(cooldown * 17.0F);
          graphics.blitSprite(RenderPipelines.CROSSHAIR, Identifier.withDefaultNamespace("hud/crosshair_attack_indicator_background"), x, y, 16, 4);
          graphics.blitSprite(RenderPipelines.CROSSHAIR, Identifier.withDefaultNamespace("hud/crosshair_attack_indicator_progress"), 16, 4, 0, 0, x, y, width, 4);
        }
        break;
      case HOTBAR:
        if (isHotbar && minecraft.getCameraEntity() == minecraft.player) {
          int centerWidth = graphics.guiWidth() / 2;
          int y = graphics.guiHeight() - 20;
          int x;
          // opposite of the vanilla hand location, extra bit to offset past the offhand slot
          if (minecraft.player.getMainArm() == HumanoidArm.RIGHT) {
            x = centerWidth - 91 - 22 - 32;
          } else {
            x = centerWidth + 91 + 6 + 32;
          }
          int height = (int)(cooldown * 19.0F);
          graphics.blitSprite(RenderPipelines.GUI_TEXTURED, Identifier.withDefaultNamespace("hud/hotbar_attack_indicator_background"), x, y, 18, 18);
          graphics.blitSprite(RenderPipelines.GUI_TEXTURED, Identifier.withDefaultNamespace("hud/hotbar_attack_indicator_progress"), 18, 18, 0, 18 - height, x, y + 18 - height, 18, height);
        }
        break;
      default:
        break;
    }
  }

  /** Renders the tooltip when targeting the gauge block */
  static void renderGaugeTooltip(GuiGraphicsExtractor graphics, DeltaTracker delta) {
    // must not be in a screen, though chat is fine
    Minecraft minecraft = Minecraft.getInstance();
    if (minecraft.gui.hud.isHidden() || minecraft.gui.screen() != null && minecraft.gui.screen().getClass() != ChatScreen.class) {
      return;
    }
    // must have a hit result
    if (minecraft.level == null || minecraft.hitResult == null || minecraft.hitResult.getType() != HitResult.Type.BLOCK) {
      return;
    }
    BlockHitResult blockHit = (BlockHitResult) minecraft.hitResult;
    BlockPos pos = blockHit.getBlockPos();

    // must be targeting a gauge
    BlockState targeted = minecraft.level.getBlockState(blockHit.getBlockPos());
    if (!targeted.is(MantleTags.Blocks.GAUGES)) {
      return;
    }
    BlockState fluidBlock = targeted;
    BlockPos fluidPos = pos;
    Direction side = blockHit.getDirection();
    if (targeted.is(MantleTags.Blocks.ATTACHED_GAUGES)) {
      if (targeted.hasProperty(BlockStateProperties.FACING)) {
        side = targeted.getValue(BlockStateProperties.FACING);
      }
      fluidPos = pos.relative(side.getOpposite());
      fluidBlock = minecraft.level.getBlockState(fluidPos);
    } else {
      side = blockHit.getDirection();
    }
    // targeted block must not be blacklisted
    if (fluidBlock.is(MantleTags.Blocks.GAUGE_BLACKLIST)) {
      return;
    }
    // block entity must have a fluid handler
    IFluidHandler handler = Capabilities.FluidHandler.BLOCK.getCapability(minecraft.level, fluidPos, side);
    if (handler == null || handler.getTanks() <= 0) {
      return;
    }
    // if the fluid is empty, just render the capacity
    FluidStack fluid = handler.getFluidInTank(0);
    List<Component> tooltip;
    if (fluid.isEmpty()) {
      tooltip = List.of(GaugeBlock.formatCapacity(handler.getTankCapacity(0)));
    } else if (fluidBlock.is(MantleTags.Blocks.HIDES_GAUGE_AMOUNT)) {
      // in the tag, don't show capacity
      Identifier id = BuiltInRegistries.FLUID.getKey(fluid.getFluid());
      tooltip = new ArrayList<>(3);
      tooltip.add(fluid.getHoverName());
      FluidTooltipHandler.appendAdvanced(id, tooltip);
      tooltip.add(GaugeBlock.formatCapacity(handler.getTankCapacity(0)).withStyle(ChatFormatting.GRAY));
      tooltip.add(FluidTooltipHandler.formatModName(id));
    } else {
      // render full fluid tooltip
      tooltip = FluidTooltipHandler.getFluidTooltip(fluid);
    }

    graphics.setComponentTooltipForNextFrame(minecraft.font, tooltip, graphics.guiWidth() / 2, graphics.guiHeight() / 2);
  }
}
