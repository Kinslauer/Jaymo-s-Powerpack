package slimeknights.mantle.client.model.util;

import com.mojang.math.Transformation;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.item.ModelRenderProperties;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ResolvedModel;
import net.minecraft.client.resources.model.sprite.AtlasManager;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.client.resources.model.sprite.TextureSlots;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4fc;

import java.util.Optional;

/**
 * What an item model type takes from a model JSON: its textures by name and how the item is held and shown. The model
 * type itself decides the quads.
 * @param textures        Textures of the model and its parents
 * @param properties      Lighting, particle and display transforms of the model
 * @param transformation  Transformation the item definition asks for
 */
public record ItemModelBase(TextureSlots textures, ModelRenderProperties properties, Matrix4fc transformation) {
  /** Material used when a model lacks a texture */
  public static final Material MISSING = new Material(MissingTextureAtlasSprite.getLocation());

  /**
   * Reads the base of an item model during baking
   * @param context         Baking context
   * @param model           Model JSON to read
   * @param parent          Transformation from the outer item models
   * @param transformation  Transformation set on this item model
   * @param particles       Textures to use for the item's particles if the model has no {@code particle} texture, first found wins
   */
  public static ItemModelBase resolve(ItemModel.BakingContext context, Identifier model, Matrix4fc parent, Optional<Transformation> transformation, String... particles) {
    ModelBaker baker = context.blockModelBaker();
    ResolvedModel resolved = baker.getModel(model);
    TextureSlots textures = resolved.getTopTextureSlots();
    Material particle = textures.getMaterial("particle");
    for (int i = 0; particle == null && i < particles.length; i++) {
      particle = textures.getMaterial(particles[i]);
    }
    Material.Baked bakedParticle = particle != null ? baker.materials().get(particle, resolved) : baker.materials().reportMissingReference("particle", resolved);
    return new ItemModelBase(textures, new ModelRenderProperties(resolved.getTopGuiLight().lightLikeBlock(), bakedParticle, resolved.getTopTransforms()), Transformation.compose(parent, transformation));
  }

  /** Checks if the model has a texture of the given name */
  public boolean hasTexture(String name) {
    return textures.getMaterial(name) != null;
  }

  /** Gets the texture of the given name, or the missing texture if the model has none */
  public Material getTexture(String name) {
    Material material = textures.getMaterial(name);
    return material != null ? material : MISSING;
  }

  /** Sets up a render layer with this model's transforms and lighting */
  public void applyTo(ItemStackRenderState.LayerRenderState layer, ItemDisplayContext displayContext) {
    properties.applyToLayer(layer, displayContext);
    layer.setLocalTransform(transformation);
  }

  /**
   * Adds a render layer drawing the given quads with their fixed colors. In menus only the quads facing the viewer are
   * drawn, as the rest cannot be seen there.
   * @return  The new layer, for models that need to change it further
   */
  public ItemStackRenderState.LayerRenderState addLayer(ItemStackRenderState output, ItemStack stack, ItemDisplayContext displayContext, ItemLayerBuilder.Built quads) {
    ItemStackRenderState.LayerRenderState layer = output.newLayer();
    applyFoil(output, layer, stack);
    int[] tints = quads.tints();
    if (tints.length > 0) {
      IntList tintLayers = layer.tintLayers();
      for (int tint : tints) {
        tintLayers.add(tint);
      }
    }
    layer.setExtents(quads::extents);
    applyTo(layer, displayContext);
    layer.setQuads(displayContext == ItemDisplayContext.GUI ? quads.front() : quads.all());
    if (quads.animated()) {
      output.setAnimated();
    }
    return layer;
  }

  /** Gives a render layer the enchantment glint if the stack shows one */
  public static void applyFoil(ItemStackRenderState output, ItemStackRenderState.LayerRenderState layer, ItemStack stack) {
    if (stack.hasFoil()) {
      layer.setFoilType(ItemStackRenderState.FoilType.STANDARD);
      output.setAnimated();
      output.appendModelIdentityElement(ItemStackRenderState.FoilType.STANDARD);
    }
  }


  /* Sprites */

  /**
   * Gets a sprite once the atlases are loaded, for models that pick their textures as an item is drawn. Item textures
   * are checked first, then block textures, the same order model baking uses.
   * @param material  Texture to find
   * @return  Sprite, or the missing sprite
   */
  public static TextureAtlasSprite getSprite(Material material) {
    AtlasManager atlases = Minecraft.getInstance().getAtlasManager();
    TextureAtlasSprite sprite = atlases.getAtlasOrThrow(AtlasIds.ITEMS).getSprite(material.sprite());
    if (isMissing(sprite)) {
      sprite = atlases.getAtlasOrThrow(AtlasIds.BLOCKS).getSprite(material.sprite());
    }
    return sprite;
  }

  /** Checks if the sprite is the missing texture */
  public static boolean isMissing(TextureAtlasSprite sprite) {
    return MissingTextureAtlasSprite.getLocation().equals(sprite.contents().name());
  }
}
