package slimeknights.mantle.client.render;

import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.TextureAtlas;

/**
 * Class for render types defined by Mantle. The full-bright structure type is gone: book structures are drawn to a
 * picture-in-picture texture with full light instead.
 */
public final class MantleRenderTypes {
  private MantleRenderTypes() {}

  /** Render type for cutout without cull (i.e. two-sided quads). Used for the fluid renderer in blocks where the player may enter the fluid (e.g. smeltery fluid). */
  public static final RenderType ENTITY_CUTOUT_NO_CULL = RenderTypes.entityCutout(TextureAtlas.LOCATION_BLOCKS, true);
  /** Render type for translucent without cull (i.e. two-sided quads). Used for the fluid renderer in blocks where the player may enter the fluid (e.g. smeltery fluid). */
  public static final RenderType ENTITY_TRANSLUCENT_NO_CULL = RenderTypes.entityTranslucent(TextureAtlas.LOCATION_BLOCKS, true);
}
