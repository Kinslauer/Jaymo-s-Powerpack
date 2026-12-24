package slimeknights.tconstruct.smeltery.client.render;

import com.jaymostinkering.neo.fluids.FluidStack;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import slimeknights.mantle.client.render.FluidModel;
import slimeknights.mantle.client.render.FluidRenderer;
import slimeknights.mantle.client.render.RenderItem;
import slimeknights.mantle.client.render.RenderingHelper;
import slimeknights.tconstruct.library.client.RenderUtils;
import slimeknights.tconstruct.smeltery.block.entity.CastingBlockEntity;
import slimeknights.tconstruct.smeltery.block.entity.tank.CastingFluidHandler;
import slimeknights.tconstruct.smeltery.client.util.CastingItemFade;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

public class CastingBlockEntityRenderer implements BlockEntityRenderer<CastingBlockEntity, CastingBlockEntityRenderer.State> {
  private final ItemModelResolver itemModelResolver;

  public CastingBlockEntityRenderer(Context context) {
    this.itemModelResolver = context.itemModelResolver();
  }

  /** What is drawn for one casting table or basin */
  public static class State extends TankRenderState {
    /** Opacity of the fluid from 0 to 255, fading as the cast cools */
    public int fluidOpacity = 0xFF;
    /** Opacity of the item being cast from 0 to 255, 0 when the output is drawn as it is */
    public int itemOpacity;
  }

  @Override
  public State createRenderState() {
    return new State();
  }

  @Override
  public void extractRenderState(CastingBlockEntity casting, State state, float partialTicks, Vec3 cameraPosition, @Nullable ModelFeatureRenderer.CrumblingOverlay breakProgress) {
    BlockEntityRenderer.super.extractRenderState(casting, state, partialTicks, cameraPosition, breakProgress);
    state.state = casting.getBlockState();
    state.fluids = FluidModel.getModel(state.state);
    List<RenderItem> renderItems = RenderItem.REGISTRY.get(state.state, List.of());
    state.renderItems = renderItems;

    // if the recipe is in progress, start fading the item away
    int timer = casting.getTimer();
    int totalTime = casting.getCoolingTime();
    int itemOpacity = 0;
    int fluidOpacity = 0xFF;
    if (timer > 0 && totalTime > 0) {
      int opacity = (4 * 0xFF) * timer / totalTime;
      // fade item in
      itemOpacity = opacity / 4;

      // fade fluid and temperature out during last 10%
      if (opacity > 3 * 0xFF) {
        fluidOpacity = (4 * 0xFF) - opacity;
      }
    }
    state.fluidOpacity = fluidOpacity;
    state.itemOpacity = 0;

    // fluids
    CastingFluidHandler tank = casting.getTank();
    state.fluid = state.fluids.isEmpty() ? FluidStack.EMPTY : tank.getFluid().copy();
    state.capacity = tank.getCapacity();
    state.offset = 0;

    // items: input is normal, output may be the recipe output instead of the current item
    if (renderItems.isEmpty()) {
      state.items = List.of();
      return;
    }
    int seed = (int) casting.getBlockPos().asLong();
    List<ItemStackRenderState> items = new ArrayList<>(2);
    ItemStackRenderState input = new ItemStackRenderState();
    RenderingHelper.extractItem(itemModelResolver, input, casting.getItem(CastingBlockEntity.INPUT), renderItems.get(0), casting.getLevel(), seed);
    items.add(input);
    if (renderItems.size() >= 2) {
      ItemStack output = casting.getItem(CastingBlockEntity.OUTPUT);
      if (itemOpacity > 0 && output.isEmpty()) {
        output = casting.getRecipeOutput();
        state.itemOpacity = itemOpacity;
      }
      ItemStackRenderState outputState = new ItemStackRenderState();
      RenderingHelper.extractItem(itemModelResolver, outputState, output, renderItems.get(1), casting.getLevel(), seed + 1);
      items.add(outputState);
    }
    state.items = items;
  }

  @Override
  public void submit(State state, PoseStack matrices, SubmitNodeCollector collector, CameraRenderState camera) {
    if (state.fluids.isEmpty() && state.items.isEmpty()) {
      return;
    }
    // rotate the matrix
    boolean isRotated = RenderingHelper.applyRotation(matrices, state.state);
    int light = state.lightCoords;

    // render fluids
    if (!state.fluids.isEmpty()) {
      // if full, start rendering with opacity for progress
      if (state.fluid.getAmount() == state.capacity) {
        RenderUtils.renderTransparentFluid(matrices, collector, state.fluids, state.fluid, state.fluidOpacity, light);
      } else {
        FluidRenderer.renderScaledModel(matrices, collector, true, state.fluids, state.fluid, 0, state.capacity, light, false);
      }
    }

    // render items
    if (!state.items.isEmpty()) {
      RenderingHelper.renderItem(matrices, collector, state.items.get(0), state.renderItems.get(0), light);
      if (state.items.size() >= 2) {
        ItemStackRenderState output = state.items.get(1);
        RenderItem outputModel = state.renderItems.get(1);
        if (state.itemOpacity > 0) {
          // tint and add opacity to the item being cast
          int color = CastingItemFade.color(state.itemOpacity, state.fluidOpacity);
          RenderingHelper.renderItem(matrices, output, outputModel, (stack, item) -> CastingItemFade.submit(item, stack, collector, light, color));
        } else {
          RenderingHelper.renderItem(matrices, collector, output, outputModel, light);
        }
      }
    }

    // pop back rotation
    if (isRotated) {
      matrices.popPose();
    }
  }
}
