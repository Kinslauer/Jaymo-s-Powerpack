package slimeknights.tconstruct.smeltery.client.util;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws the item a cast is cooling into: see-through while it forms and tinted by how hot it still is. Upstream wrapped
 * the render buffers to tint whatever the item drew; here the item's quads are drawn again through the see-through item
 * sheets. Items drawn by a special renderer (heads, banners) are drawn as they are.
 */
public final class CastingItemFade {
  private CastingItemFade() {}

  /**
   * Gets the colour to draw the cooling item with
   * @param alpha        Opacity of the item from 0 to 255. 255 is the end of the animation.
   * @param temperature  Temperature of the item from 0 to 255. 0 is the end of the animation when the item is "cool"/untinted
   */
  public static int color(int alpha, int temperature) {
    // alpha is a direct fade from 0 to 255
    alpha = Mth.clamp(alpha, 0, 0xFF);
    // RGB based on temperature, fades from 0xB06020 tint to 0xFFFFFF
    temperature = Mth.clamp(temperature, 0, 0xFF);
    int red   = 0xFF - (temperature * (0xFF - 0xB0) / 0xFF);
    int green = 0xFF - (temperature * (0xFF - 0x60) / 0xFF);
    int blue  = 0xFF - (temperature * (0xFF - 0x20) / 0xFF);
    return ARGB.color(alpha, red, green, blue);
  }

  /**
   * Draws an item with every quad multiplied by a colour
   * @param item       Item to draw
   * @param matrices   Matrix stack instance
   * @param collector  Submit collector
   * @param light      Model light
   * @param color      Colour from {@link #color(int, int)}
   */
  public static void submit(ItemStackRenderState item, PoseStack matrices, SubmitNodeCollector collector, int light, int color) {
    for (int i = 0; i < item.activeLayerCount; i++) {
      ItemStackRenderState.LayerRenderState layer = item.layers[i];
      if (layer.specialRenderer != null) {
        layer.submit(matrices, collector, light, OverlayTexture.NO_OVERLAY, 0);
        continue;
      }
      List<BakedQuad> blockQuads = new ArrayList<>();
      List<BakedQuad> itemQuads = new ArrayList<>();
      for (BakedQuad quad : layer.quads.all()) {
        (quad.materialInfo().sprite().atlasLocation().equals(TextureAtlas.LOCATION_BLOCKS) ? blockQuads : itemQuads).add(quad);
      }
      int[] tints = layer.tintLayers != null ? layer.tintLayers.toIntArray() : ItemStackRenderState.LayerRenderState.EMPTY_TINTS;
      matrices.pushPose();
      layer.applyTransform(matrices.last());
      submitQuads(matrices, collector, Sheets.translucentBlockItemSheet(), blockQuads, tints, light, color);
      submitQuads(matrices, collector, Sheets.translucentItemSheet(), itemQuads, tints, light, color);
      matrices.popPose();
    }
  }

  private static void submitQuads(PoseStack matrices, SubmitNodeCollector collector, RenderType renderType, List<BakedQuad> quads, int[] tints, int light, int color) {
    if (quads.isEmpty()) {
      return;
    }
    collector.submitCustomGeometry(matrices, renderType, (pose, consumer) -> {
      QuadInstance instance = new QuadInstance();
      instance.setLightCoords(light);
      instance.setOverlayCoords(OverlayTexture.NO_OVERLAY);
      for (BakedQuad quad : quads) {
        BakedQuad.MaterialInfo material = quad.materialInfo();
        int tintIndex = material.tintIndex();
        int tint = material.isTinted() && tintIndex >= 0 && tintIndex < tints.length ? tints[tintIndex] : -1;
        instance.setColor(ARGB.multiply(tint, color));
        consumer.putBakedQuad(pose, quad, instance);
      }
    });
  }
}
