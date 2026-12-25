package slimeknights.tconstruct.smeltery.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import slimeknights.mantle.client.render.FluidModel;
import slimeknights.tconstruct.common.config.Config;
import slimeknights.tconstruct.library.client.RenderUtils;
import slimeknights.tconstruct.library.fluid.FluidTankAnimated;
import slimeknights.tconstruct.smeltery.block.entity.ITankBlockEntity;

import javax.annotation.Nullable;

/** Renderer for {@link ITankBlockEntity} without an inventory */
public class TankBlockEntityRenderer<T extends BlockEntity & ITankBlockEntity> implements BlockEntityRenderer<T, TankRenderState> {
  @SuppressWarnings("unused")  // lambda parameter
  public TankBlockEntityRenderer(Context context) {}

  @Override
  public TankRenderState createRenderState() {
    return new TankRenderState();
  }

  @Override
  public void extractRenderState(T tile, TankRenderState state, float partialTicks, Vec3 cameraPosition, @Nullable ModelFeatureRenderer.CrumblingOverlay breakProgress) {
    BlockEntityRenderer.super.extractRenderState(tile, state, partialTicks, cameraPosition, breakProgress);
    state.state = tile.getBlockState();
    state.fluids = Config.CLIENT.tankFluidModel.get() ? FluidModel.EMPTY : FluidModel.getModel(state.state);
    extractTank(tile.getTank(), state, partialTicks);
  }

  /** Reads an animated tank into the render state */
  static void extractTank(FluidTankAnimated tank, TankRenderState state, float partialTicks) {
    if (state.fluids.isEmpty()) {
      state.fluid = com.jaymostinkering.neo.fluids.FluidStack.EMPTY;
      return;
    }
    state.fluid = tank.getFluid().copy();
    state.capacity = tank.getCapacity();
    state.offset = RenderUtils.updateRenderOffset(tank, partialTicks);
  }

  @Override
  public void submit(TankRenderState state, PoseStack matrices, SubmitNodeCollector collector, CameraRenderState camera) {
    // render the fluid
    if (!state.fluids.isEmpty()) {
      RenderUtils.renderFluidTank(matrices, collector, state.fluids, state.fluid, state.capacity, state.offset, state.lightCoords, true);
    }
  }
}
