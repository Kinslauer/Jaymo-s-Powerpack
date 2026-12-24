package slimeknights.tconstruct.library.client.data.material;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import slimeknights.tconstruct.library.client.data.spritetransformer.ISpriteTransformer;
import slimeknights.tconstruct.library.client.data.util.AbstractSpriteReader;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

/** Makes the textures of a tool part in a material's colours */
public class MaterialPartTextureGenerator {
  /** Path to textures outputted by this generator */
  public static final String FOLDER = "textures";

  private MaterialPartTextureGenerator() {}

  /** Gets the output path for a given sprite */
  public static Identifier outputPath(PartSpriteInfo part, MaterialSpriteInfo material) {
    // path format: pNamespace:pPath_mNamespace_mPath
    Identifier materialTexture = material.getTexture();
    return part.getPath().withSuffix("_" + materialTexture.getNamespace() + "_" + materialTexture.getPath());
  }

  /**
   * Generates the given sprite
   * @param spriteReader    Reader to find existing sprites
   * @param material        Material for the sprite
   * @param part            Part for the sprites
   * @param saver           Function to save the images
   * @param metaSaver       Function to save the animation metadata
   */
  public static void generateSprite(AbstractSpriteReader spriteReader, MaterialSpriteInfo material, PartSpriteInfo part, Identifier spritePath, BiConsumer<Identifier, NativeImage> saver, BiConsumer<Identifier,JsonObject> metaSaver) {
    // image does not exist? first step is to find a base image
    NativeImage base = null;
    for (String fallback : material.getFallbacks()) {
      base = part.getTexture(spriteReader, fallback);
      if (base != null) {
        break;
      }
    }
    // no fallback existed, try the main one
    if (base == null) {
      base = part.getTexture(spriteReader, "");
    }
    if (base == null) {
      throw new IllegalStateException("Missing sprite at " + part.getPath() + ".png, cannot generate textures");
    }
    // successfully found a texture, now transform and save
    ISpriteTransformer transformer = material.getTransformer();
    NativeImage transformed = transformer.transformCopy(base, part.isAllowAnimated());
    spriteReader.track(transformed);
    saver.accept(spritePath, transformed);
    if (part.isAllowAnimated()) {
      JsonObject meta = transformer.animationMeta(base);
      if (meta != null) {
        metaSaver.accept(spritePath, meta);
      }
    }
  }


  /* Static callbacks */

  /** List of callbacks */
  private static final List<IPartTextureCallback> TEXTURE_CALLBACKS = new ArrayList<>();

  /** Registers a callback to run whenever sprites are generated. */
  public static void registerCallback(IPartTextureCallback callback) {
    TEXTURE_CALLBACKS.add(callback);
  }

  /** Runs all callbacks */
  public static void runCallbacks(@Nullable ResourceManager manager) {
    for (IPartTextureCallback callback : TEXTURE_CALLBACKS) {
      callback.accept(manager);
    }
  }

  public interface IPartTextureCallback {
    /**
     * Tells the given callback that texture generating is either starting or ending. 
     * @param manager  If nonnull, generating is starting. If null, it is ending
     */
    void accept(@Nullable ResourceManager manager);
  }
}
