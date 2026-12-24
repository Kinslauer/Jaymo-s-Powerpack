package slimeknights.tconstruct.smeltery.client.render;

import com.jaymostinkering.neo.fluids.FluidStack;
import com.jaymostinkering.neo.fluids.capability.IFluidHandler;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;
import slimeknights.mantle.client.render.FluidCuboid;
import slimeknights.mantle.client.render.FluidModel;
import slimeknights.mantle.client.render.FluidRenderer;
import slimeknights.tconstruct.smeltery.block.entity.GaugeBlockEntity;

import javax.annotation.Nullable;
import java.util.List;

/** Renderer for the obsidian gauge block */
public class GaugeBlockEntityRenderer implements BlockEntityRenderer<GaugeBlockEntity, TankRenderState> {
  @SuppressWarnings("unused")  // lambda parameter
  public GaugeBlockEntityRenderer(Context context) {}

  @Override
  public TankRenderState createRenderState() {
    return new TankRenderState();
  }

  @Override
  public void extractRenderState(GaugeBlockEntity tile, TankRenderState state, float partialTicks, Vec3 cameraPosition, @Nullable ModelFeatureRenderer.CrumblingOverlay breakProgress) {
    BlockEntityRenderer.super.extractRenderState(tile, state, partialTicks, cameraPosition, breakProgress);
    state.state = tile.getBlockState();
    state.fluids = FluidModel.getModel(state.state);
    state.fluid = FluidStack.EMPTY;
    if (!state.fluids.isEmpty()) {
      IFluidHandler tank = tile.getTank();
      if (tank.getTanks() > 0) {
        state.fluid = tank.getFluidInTank(0).copy();
      }
    }
  }

  @Override
  public void submit(TankRenderState state, PoseStack matrices, SubmitNodeCollector collector, CameraRenderState camera) {
    FluidStack fluid = state.fluid;
    if (!fluid.isEmpty()) {
      List<FluidCuboid> fluids = state.fluids.getFluids();
      int light = state.lightCoords;
      collector.submitCustomGeometry(matrices, FluidRenderer.getRenderType(fluid.getFluid()), (pose, consumer) ->
        FluidRenderer.renderCuboids(FluidRenderer.poseStack(pose), consumer, fluids, fluid, light));
    }
  }
}
