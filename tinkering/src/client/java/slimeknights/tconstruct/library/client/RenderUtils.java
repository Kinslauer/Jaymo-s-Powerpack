package slimeknights.tconstruct.library.client;

import com.jaymostinkering.neo.client.extensions.common.IClientFluidTypeExtensions;
import com.jaymostinkering.neo.fluids.FluidStack;
import com.jaymostinkering.neo.fluids.FluidType;
import com.mojang.blaze3d.vertex.PoseStack;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import slimeknights.mantle.client.render.FluidCuboid;
import slimeknights.mantle.client.render.FluidModel;
import slimeknights.mantle.client.render.FluidRenderer;
import slimeknights.tconstruct.library.fluid.FluidTankAnimated;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class RenderUtils {
  /**
   * Adds a fluid cuboid with transparency
   * @param matrices   Matrix stack instance
   * @param collector  Submit collector
   * @param fluid      Fluid to render
   * @param opacity    Fluid opacity to blend in
   * @param light      Quad lighting
   * @param model      Fluid model instance
   */
  public static void renderTransparentFluid(PoseStack matrices, SubmitNodeCollector collector, FluidModel model, FluidStack fluid, int opacity, int light) {
    // nothing to render? skip
    if (opacity < 0 || fluid.isEmpty() || model.isEmpty()) {
      return;
    }
    IClientFluidTypeExtensions attributes = IClientFluidTypeExtensions.of(fluid.getFluid());
    TextureAtlasSprite still = FluidRenderer.getBlockSprite(attributes.getStillTexture(fluid));
    TextureAtlasSprite flowing = FluidRenderer.getBlockSprite(attributes.getFlowingTexture(fluid));
    int fluidLight = FluidRenderer.withBlockLight(light, FluidType.of(fluid.getFluid()).getLightLevel(fluid));

    // add in fluid opacity if given
    int tint = attributes.getTintColor(fluid);
    boolean faded = opacity < 0xFF;
    if (faded) {
      // alpha is top 8 bits, multiply by opacity and divide out remainder
      int alpha = ((tint >> 24) & 0xFF) * opacity / 0xFF;
      // clear bits in color and or in the new alpha
      tint = (tint & 0xFFFFFF) | (alpha << 24);
    }
    int color = tint;
    // a fading fluid has to blend, whatever layer the fluid itself is drawn in
    collector.submitCustomGeometry(matrices, faded ? FluidRenderer.getRenderType(true, true) : FluidRenderer.getRenderType(fluid.getFluid()), (pose, consumer) -> {
      PoseStack local = FluidRenderer.poseStack(pose);
      for (FluidCuboid cube : model.getFluids()) {
        FluidRenderer.renderCuboid(local, consumer, cube, still, flowing, color, fluidLight);
      }
    });
  }

  /**
   * Moves a tank's fluid level a step towards its real level, for the frame being drawn. Called while the block entity
   * is read into its render state.
   * @param tank          Tank to update
   * @param partialTicks  Partial ticks
   * @return  Offset to draw the fluid with
   */
  public static float updateRenderOffset(FluidTankAnimated tank, float partialTicks) {
    if (tank.getFluid().isEmpty() || tank.getCapacity() <= 0) {
      // clear render offset if no liquid
      tank.setRenderOffset(0);
      return 0;
    }
    float offset = tank.getRenderOffset();
    if (offset > 1.2f || offset < -1.2f) {
      offset = offset - ((offset / 12f + 0.1f) * partialTicks);
      tank.setRenderOffset(offset);
      return offset;
    }
    tank.setRenderOffset(0);
    return 0;
  }

  /**
   * Add textured quads for a fluid tank
   * @param matrices   Matrix stack instance
   * @param collector  Submit collector
   * @param model      Model instance
   * @param liquid     Fluid in the tank
   * @param capacity   Size of the tank
   * @param offset     Fluid amount offset from {@link #updateRenderOffset(FluidTankAnimated, float)}
   * @param light      Quad lighting
   * @param flipGas    If true, flips gas cubes
   */
  public static void renderFluidTank(PoseStack matrices, SubmitNodeCollector collector, FluidModel model, FluidStack liquid, int capacity, float offset, int light, boolean flipGas) {
    if (!liquid.isEmpty() && capacity > 0) {
      FluidRenderer.renderScaledModel(matrices, collector, true, model, liquid, offset, capacity, light, flipGas);
    }
  }

  public static int alpha(int c) {
    return (c >> 24) & 0xFF;
  }

  public static int red(int c) {
    return (c >> 16) & 0xFF;
  }

  public static int green(int c) {
    return (c >> 8) & 0xFF;
  }

  public static int blue(int c) {
    return (c) & 0xFF;
  }
}
