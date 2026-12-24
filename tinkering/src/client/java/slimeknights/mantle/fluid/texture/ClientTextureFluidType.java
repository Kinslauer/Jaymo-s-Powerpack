package slimeknights.mantle.fluid.texture;

import com.mojang.blaze3d.vertex.PoseStack;
import lombok.RequiredArgsConstructor;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import com.jaymostinkering.neo.client.extensions.common.IClientFluidTypeExtensions;
import com.jaymostinkering.neo.fluids.FluidType;
import org.joml.Vector3f;
import slimeknights.mantle.client.render.FluidRenderer;

import javax.annotation.Nullable;

/** Implementation of {@link IClientFluidTypeExtensions} using {@link FluidTexture}. Register in {@link com.jaymostinkering.neo.client.extensions.common.RegisterClientExtensionsEvent}. */
@RequiredArgsConstructor
public class ClientTextureFluidType implements IClientFluidTypeExtensions {
  protected final FluidType type;
  private Vector3f fogColor;

  @Override
  public int getTintColor() {
    return FluidTextureManager.getColor(type);
  }

  @Override
  public Identifier getStillTexture() {
    return FluidTextureManager.getStillTexture(type);
  }

  @Override
  public Identifier getFlowingTexture() {
    return FluidTextureManager.getFlowingTexture(type);
  }

  @Nullable
  @Override
  public Identifier getOverlayTexture() {
    return FluidTextureManager.getOverlayTexture(type);
  }

  @Nullable
  @Override
  public Identifier getRenderOverlayTexture(Minecraft mc) {
    return FluidTextureManager.getCameraTexture(type);
  }

  @Override
  public void renderOverlay(Minecraft mc, PoseStack poseStack, SubmitNodeCollector collector) {
    FluidTexture data = FluidTextureManager.getData(type);
    Identifier camera = data.camera();
    if (camera != null) {
      FluidRenderer.renderCamera(mc, poseStack, collector, camera, data.cameraOpacity(), data.color());
    }
  }

  @Override
  public Vector3f modifyFogColor(Camera camera, float partialTick, ClientLevel level, int renderDistance, float darkenWorldAmount, Vector3f fluidFogColor) {
    // nothing to do if fog color is white
    int fluidColor = FluidTextureManager.getData(type).fogColor();
    if (fluidColor != -1) {
      // cache the vector for fog color to reduce computation time
      if (fogColor == null) {
        fogColor = new Vector3f(ARGB.red(fluidColor) / 255f, ARGB.green(fluidColor) / 255f, ARGB.blue(fluidColor) / 255f);
      }
      fluidFogColor.x *= fogColor.x;
      fluidFogColor.y *= fogColor.y;
      fluidFogColor.z *= fogColor.z;
    }
    return fluidFogColor;
  }

  @Override
  public void modifyFogRender(Camera camera, FogData fog, float renderDistance, float partialTick) {
    FluidTexture data = FluidTextureManager.getData(type);
    if (data.fogShape() != null) {
      // same as lava: the fluid's fog also hides the sky and clouds
      fog.environmentalStart = Math.min(fog.environmentalStart, data.fogStart());
      fog.environmentalEnd = Math.min(fog.environmentalEnd, data.fogEnd());
      fog.skyEnd = Math.min(fog.skyEnd, fog.environmentalEnd);
      fog.cloudEnd = Math.min(fog.cloudEnd, fog.environmentalEnd);
    }
  }
}
