package slimeknights.tconstruct.smeltery.client.render;

import com.jaymostinkering.neo.client.extensions.common.IClientFluidTypeExtensions;
import com.jaymostinkering.neo.fluids.FluidStack;
import com.jaymostinkering.neo.fluids.FluidType;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import slimeknights.mantle.client.render.FluidCuboid;
import slimeknights.mantle.client.render.FluidModel;
import slimeknights.mantle.client.render.FluidRenderer;
import slimeknights.mantle.client.render.FluidRenderer.FaucetLayer;
import slimeknights.mantle.client.render.RenderingHelper;
import slimeknights.tconstruct.smeltery.block.FaucetBlock;
import slimeknights.tconstruct.smeltery.block.entity.FaucetBlockEntity;

import javax.annotation.Nullable;
import java.util.List;

/** Renderer for {@link FaucetBlockEntity} */
public class FaucetBlockEntityRenderer implements BlockEntityRenderer<FaucetBlockEntity, FaucetBlockEntityRenderer.State> {
  @SuppressWarnings("unused")  // functional interface argument
  public FaucetBlockEntityRenderer(Context context) {}

  /** What is drawn for one faucet */
  public static class State extends BlockEntityRenderState {
    /** Fluid being poured, empty to draw nothing */
    public FluidStack fluid = FluidStack.EMPTY;
    /** Way the faucet faces */
    public Direction direction = Direction.NORTH;
    /** Fluid drawn in the faucet itself */
    public List<FluidCuboid> fluids = List.of();
    /** Fluid drawn in the blocks below */
    public List<FaucetLayer> below = List.of();
  }

  @Override
  public State createRenderState() {
    return new State();
  }

  @Override
  public void extractRenderState(FaucetBlockEntity faucet, State state, float partialTicks, Vec3 cameraPosition, @Nullable ModelFeatureRenderer.CrumblingOverlay breakProgress) {
    BlockEntityRenderer.super.extractRenderState(faucet, state, partialTicks, cameraPosition, breakProgress);
    state.fluid = FluidStack.EMPTY;
    FluidStack renderFluid = faucet.getRenderFluid();
    Level world = faucet.getLevel();
    if (!faucet.isPouring() || renderFluid.isEmpty() || world == null) {
      return;
    }
    // fetch faucet model to determine where to render fluids
    BlockState blockState = faucet.getBlockState();
    List<FluidCuboid> fluids = FluidModel.getFluids(blockState);
    if (!fluids.isEmpty()) {
      state.fluid = renderFluid.copy();
      state.fluids = fluids;
      state.direction = blockState.getValue(FaucetBlock.FACING);
      state.below = FluidRenderer.collectFaucetFluids(world, faucet.getBlockPos(), state.direction);
    }
  }

  @Override
  public void submit(State state, PoseStack matrices, SubmitNodeCollector collector, CameraRenderState camera) {
    FluidStack renderFluid = state.fluid;
    if (renderFluid.isEmpty()) {
      return;
    }
    // if side, rotate fluid model
    boolean isRotated = RenderingHelper.applyRotation(matrices, state.direction);

    // fluid props
    IClientFluidTypeExtensions attributes = IClientFluidTypeExtensions.of(renderFluid.getFluid());
    int color = attributes.getTintColor(renderFluid);
    TextureAtlasSprite still = FluidRenderer.getBlockSprite(attributes.getStillTexture(renderFluid));
    TextureAtlasSprite flowing = FluidRenderer.getBlockSprite(attributes.getFlowingTexture(renderFluid));
    int light = FluidRenderer.withBlockLight(state.lightCoords, FluidType.of(renderFluid.getFluid()).getLightLevel(renderFluid));

    collector.submitCustomGeometry(matrices, FluidRenderer.getRenderType(renderFluid.getFluid()), (pose, consumer) -> {
      PoseStack local = FluidRenderer.poseStack(pose);
      // render all cubes in the model
      for (FluidCuboid cube : state.fluids) {
        FluidRenderer.renderCuboid(local, consumer, cube, still, flowing, color, light);
      }
      // render into the block(s) below
      FluidRenderer.renderFaucetFluids(state.below, local, consumer, still, flowing, color, light);
    });

    // if rotated, pop back rotation
    if (isRotated) {
      matrices.popPose();
    }
  }

  /** The stream runs into the block below, so the faucet is drawn whenever it is in range */
  @Override
  public boolean shouldRenderOffScreen() {
    return true;
  }
}
