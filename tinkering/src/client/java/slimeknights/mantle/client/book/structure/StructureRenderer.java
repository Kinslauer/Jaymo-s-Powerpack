package slimeknights.mantle.client.book.structure;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import com.mojang.blaze3d.platform.Lighting;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import slimeknights.mantle.Mantle;
import slimeknights.mantle.client.book.structure.level.TemplateLevel;

import javax.annotation.Nullable;

/** Draws book structures to a texture for the GUI, block by block, through the same path as moving blocks. */
public class StructureRenderer extends PictureInPictureRenderer<StructureRenderState> {
  private long lastPrintedErrorTimeMs = -1;

  @Override
  public Class<StructureRenderState> getRenderStateClass() {
    return StructureRenderState.class;
  }

  @Override
  protected void renderToTexture(StructureRenderState state, PoseStack poseStack, SubmitNodeCollector collector) {
    // a failure here would crash the frame, so a broken structure is skipped with an occasional log line instead
    try {
      Minecraft.getInstance().gameRenderer.lighting().setupFor(Lighting.Entry.ITEMS_3D);
      StructureInfo info = state.info();
      poseStack.mulPose(state.rotation());
      poseStack.translate(info.structureLength / -2f, info.structureHeight / -2f, info.structureWidth / -2f);

      TemplateLevel level = state.level();
      for (int h = 0; h < info.structureHeight; h++) {
        for (int l = 0; l < info.structureLength; l++) {
          for (int w = 0; w < info.structureWidth; w++) {
            BlockPos pos = new BlockPos(l, h, w);
            BlockState blockState = level.getBlockState(pos);
            if (!blockState.isAir()) {
              poseStack.pushPose();
              poseStack.translate(l, h, w);
              collector.submitMovingBlock(poseStack, new TemplateBlock(level, pos, blockState), 0);
              poseStack.popPose();
            }
          }
        }
      }
    } catch (RuntimeException e) {
      long now = System.currentTimeMillis();
      if (now > this.lastPrintedErrorTimeMs + 1000) {
        Mantle.logger.error("Failed to render structure", e);
        this.lastPrintedErrorTimeMs = now;
      }
    }
  }

  @Override
  protected float getTranslateY(int height, int guiScale) {
    return height / 2f;
  }

  @Override
  protected String getTextureLabel() {
    return "mantle book structure";
  }

  /** One block of the structure, reading its neighbours from the structure so hidden faces are culled */
  private static class TemplateBlock extends MovingBlockRenderState {
    private final TemplateLevel level;

    private TemplateBlock(TemplateLevel level, BlockPos pos, BlockState state) {
      this.level = level;
      this.blockPos = pos;
      this.randomSeedPos = pos;
      this.blockState = state;
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
      return level.getBlockState(pos);
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
      return level.getFluidState(pos);
    }

    @Nullable
    @Override
    public BlockEntity getBlockEntity(BlockPos pos) {
      return level.getBlockEntity(pos);
    }

    @Override
    public int getBrightness(LightLayer layer, BlockPos pos) {
      return 15;
    }

    @Override
    public int getRawBrightness(BlockPos pos, int darkening) {
      return 15;
    }

    @Override
    public CardinalLighting cardinalLighting() {
      return level.cardinalLighting();
    }

    @Override
    public int getBlockTint(BlockPos pos, ColorResolver color) {
      return level.getBlockTint(pos, color);
    }

    @Override
    public int getHeight() {
      return level.getHeight();
    }

    @Override
    public int getMinY() {
      return level.getMinY();
    }
  }
}
