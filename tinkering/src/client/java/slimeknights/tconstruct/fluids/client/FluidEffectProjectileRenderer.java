package slimeknights.tconstruct.fluids.client;

import com.jaymostinkering.neo.fluids.FluidStack;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider.Context;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import slimeknights.mantle.client.render.FluidCuboid;
import slimeknights.mantle.client.render.FluidRenderer;
import slimeknights.tconstruct.fluids.entity.FluidEffectProjectile;

import java.util.List;

/** Renderer for {@link FluidEffectProjectile} */
public class FluidEffectProjectileRenderer extends EntityRenderer<FluidEffectProjectile, FluidEffectProjectileRenderer.State> {
  private final List<FluidCuboid> fluids;
  public FluidEffectProjectileRenderer(Context context) {
    super(context);
    this.fluids = List.of(
      FluidCuboid.builder().from(-4,  0,  0).to(-2,  2,  2).build(),
      FluidCuboid.builder().from( 0, -4,  0).to( 2, -2,  2).build(),
      FluidCuboid.builder().from( 0,  0, -4).to( 2,  2, -2).build(),
      FluidCuboid.builder().from( 2,  0,  0).to( 4,  2,  2).build(),
      FluidCuboid.builder().from( 0,  0,  0).to( 2,  4,  2).build(),
      FluidCuboid.builder().from( 0,  0,  2).to( 2,  2,  4).build());
  }

  @Override
  public State createRenderState() {
    return new State();
  }

  @Override
  public void extractRenderState(FluidEffectProjectile entity, State state, float partialTicks) {
    super.extractRenderState(entity, state, partialTicks);
    state.yRot = entity.getYRot(partialTicks);
    state.xRot = entity.getXRot(partialTicks);
    state.fluid = entity.getFluid().copy();
  }

  @Override
  public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
    FluidStack fluid = state.fluid;
    if (!fluid.isEmpty()) {
      poseStack.pushPose();
      poseStack.translate(0.0D, 0.15F, 0.0D);
      poseStack.rotateDegrees(Axis.YP, state.yRot - 90.0F);
      poseStack.rotateDegrees(Axis.ZP, state.xRot);
      int light = state.lightCoords;
      collector.submitCustomGeometry(poseStack, FluidRenderer.getRenderType(fluid.getFluid()), (pose, buffer) ->
        FluidRenderer.renderCuboids(FluidRenderer.poseStack(pose), buffer, fluids, fluid, light));
      poseStack.popPose();
    }
    super.submit(state, poseStack, collector, camera);
  }

  /** What the renderer keeps of a fluid shot between the tick and the draw */
  public static class State extends EntityRenderState {
    public FluidStack fluid = FluidStack.EMPTY;
    public float yRot;
    public float xRot;
  }
}
