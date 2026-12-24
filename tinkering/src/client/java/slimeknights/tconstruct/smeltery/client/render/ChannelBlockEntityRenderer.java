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
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Plane;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import slimeknights.mantle.client.render.ChannelFluids;
import slimeknights.mantle.client.render.FluidCuboid;
import slimeknights.mantle.client.render.FluidRenderer;
import slimeknights.mantle.client.render.FluidRenderer.FaucetLayer;
import slimeknights.mantle.client.render.RenderingHelper;
import slimeknights.tconstruct.smeltery.block.ChannelBlock;
import slimeknights.tconstruct.smeltery.block.ChannelBlock.ChannelConnection;
import slimeknights.tconstruct.smeltery.block.entity.ChannelBlockEntity;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** Renderer for {@link ChannelBlockEntity} */
public class ChannelBlockEntityRenderer implements BlockEntityRenderer<ChannelBlockEntity, ChannelBlockEntityRenderer.State> {
  @SuppressWarnings("unused")  // argument for a functional interface
  public ChannelBlockEntityRenderer(Context context) {}

  /** One piece of fluid in a channel, turned to face a side. Up means it is drawn as it is. */
  public record Piece(FluidCuboid cube, Direction rotation) {}

  /** What is drawn for one channel */
  public static class State extends BlockEntityRenderState {
    /** Fluid in the channel, empty to draw nothing */
    public FluidStack fluid = FluidStack.EMPTY;
    /** Fluid drawn in the channel itself */
    public List<Piece> pieces = List.of();
    /** Fluid drawn in the blocks below */
    public List<FaucetLayer> below = List.of();
  }

  @Override
  public State createRenderState() {
    return new State();
  }

  @Override
  public void extractRenderState(ChannelBlockEntity te, State renderState, float partialTicks, Vec3 cameraPosition, @Nullable ModelFeatureRenderer.CrumblingOverlay breakProgress) {
    BlockEntityRenderer.super.extractRenderState(te, renderState, partialTicks, cameraPosition, breakProgress);
    renderState.fluid = FluidStack.EMPTY;
    FluidStack fluid = te.getFluid();
    if (fluid.isEmpty()) {
      return;
    }

    // fetch model properties
    Level world = te.getLevel();
    if (world == null) {
      return;
    }
    BlockPos pos = te.getBlockPos();
    BlockState state = te.getBlockState();
    ChannelFluids model = ChannelFluids.REGISTRY.get(state.getBlock());
    if (model == null) {
      return;
    }
    renderState.fluid = fluid.copy();
    List<Piece> pieces = new ArrayList<>();

    // sides first, while doing so we will determine center "flow"
    FluidCuboid cube;
    Direction centerFlow = Direction.UP;
    for (Direction direction : Plane.HORIZONTAL) {
      // check if we have that side on the block
      ChannelConnection connection = state.getValue(ChannelBlock.DIRECTION_MAP.get(direction));
      if (connection.canFlow()) {
        // get the relevant fluid model
        if (te.isFlowing(direction)) {
          cube = model.side().flow(connection == ChannelConnection.OUT);

          // add to center direction
          if (connection == ChannelConnection.OUT) {
            // if unset (up), use this direction
            if (centerFlow == Direction.UP) {
              centerFlow = direction;
              // if set and it disagrees, set the fail state (down)
            } else if (centerFlow != direction) {
              centerFlow = Direction.DOWN;
            }
          }
          // the extra edge against other blocks
          if (!world.getBlockState(pos.relative(direction)).is(state.getBlock())) {
            pieces.add(new Piece(model.side().edge(), direction));
          }
        } else {
          cube = model.side().still();
        }
        pieces.add(new Piece(cube, direction));
      }
    }

    // center
    if (centerFlow.getAxis().isVertical()) {
      pieces.add(new Piece(model.center(false), Direction.UP));
    } else {
      pieces.add(new Piece(model.center(true), centerFlow));
    }

    // flow downwards
    renderState.below = List.of();
    if (state.getValue(ChannelBlock.DOWN) && te.isFlowing(Direction.DOWN)) {
      cube = model.down();
      if (cube != null) {
        pieces.add(new Piece(cube, Direction.UP));
      }
      // into the block(s) below
      renderState.below = FluidRenderer.collectFaucetFluids(world, pos, Direction.DOWN);
    }
    renderState.pieces = pieces;
  }

  @Override
  public void submit(State state, PoseStack matrices, SubmitNodeCollector collector, CameraRenderState camera) {
    FluidStack fluid = state.fluid;
    if (fluid.isEmpty()) {
      return;
    }
    // fluid attributes
    IClientFluidTypeExtensions attributes = IClientFluidTypeExtensions.of(fluid.getFluid());
    TextureAtlasSprite still = FluidRenderer.getBlockSprite(attributes.getStillTexture(fluid));
    TextureAtlasSprite flowing = FluidRenderer.getBlockSprite(attributes.getFlowingTexture(fluid));
    int color = attributes.getTintColor(fluid);
    int light = FluidRenderer.withBlockLight(state.lightCoords, FluidType.of(fluid.getFluid()).getLightLevel(fluid));

    collector.submitCustomGeometry(matrices, FluidRenderer.getRenderType(fluid.getFluid()), (pose, consumer) -> {
      PoseStack local = FluidRenderer.poseStack(pose);
      for (Piece piece : state.pieces) {
        // apply rotation for the side
        boolean isRotated = RenderingHelper.applyRotation(local, piece.rotation());
        FluidRenderer.renderCuboid(local, consumer, piece.cube(), still, flowing, color, light);
        // undo rotation
        if (isRotated) {
          local.popPose();
        }
      }
      // render into the block(s) below
      FluidRenderer.renderFaucetFluids(state.below, local, consumer, still, flowing, color, light);
    });
  }

  /** The stream runs into the block below, so the channel is drawn whenever it is in range */
  @Override
  public boolean shouldRenderOffScreen() {
    return true;
  }
}
