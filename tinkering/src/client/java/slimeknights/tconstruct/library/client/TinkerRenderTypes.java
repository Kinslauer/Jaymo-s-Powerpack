package slimeknights.tconstruct.library.client;

import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.LayeringTransform;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import slimeknights.tconstruct.TConstruct;

public final class TinkerRenderTypes {
  private TinkerRenderTypes() {}

  /** Lines drawn over everything, whatever stands in front of them */
  private static final RenderPipeline ERROR_BLOCK_PIPELINE = RenderPipelines.register(
    RenderPipeline.builder(RenderPipelines.LINES_SNIPPET)
                  .withLocation(TConstruct.getResource("pipeline/error_block"))
                  .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
                  .withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS, false))
                  .build());

  /** Render type for the error block that is seen through everything, mostly based on the lines render type */
  public static final RenderType ERROR_BLOCK = RenderType.create(
    TConstruct.resourceString("lines"),
    RenderSetup.builder(ERROR_BLOCK_PIPELINE).setLayeringTransform(LayeringTransform.VIEW_OFFSET_Z_LAYERING).createRenderSetup());
}
