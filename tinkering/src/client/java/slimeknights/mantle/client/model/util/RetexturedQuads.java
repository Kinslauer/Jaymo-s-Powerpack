package slimeknights.mantle.client.model.util;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.renderer.block.dispatch.ModelState;
import net.minecraft.client.resources.model.ResolvedModel;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.client.resources.model.sprite.TextureSlots;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import slimeknights.mantle.Mantle;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The quads of a model of which some textures can be swapped for the texture of any block after baking, as the legs of
 * a table take the planks it was made from.
 *
 * <p>The model is baked three times: once as written, and twice with the swappable textures set to two different
 * stand-in textures. A quad whose texture differs between the last two bakes is one that uses a swappable texture. To
 * swap, such a quad keeps its shape and has its texture coordinates moved onto the new texture.
 */
public final class RetexturedQuads {
  private static final Identifier FIRST_MARKER = Identifier.withDefaultNamespace("block/stone");
  private static final Identifier SECOND_MARKER = Identifier.withDefaultNamespace("block/dirt");
  /** Sides a quad collection is split by, null being the quads that are always drawn */
  private static final Direction[] SIDES = { null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST };

  /** Quads as the model is written */
  private final QuadCollection normal;
  /** Quads of {@link #normal} that take the new texture */
  private final Set<BakedQuad> retextured;
  /** Quads for each block already asked for */
  private final Map<Block, QuadCollection> cache = new ConcurrentHashMap<>();

  private RetexturedQuads(QuadCollection normal, Set<BakedQuad> retextured) {
    this.normal = normal;
    this.retextured = retextured;
  }

  /**
   * Bakes a model for retexturing
   * @param baker       Model baker
   * @param model       Model to bake
   * @param textures    Textures of the model
   * @param state       Rotation of the model
   * @param retextured  Names of the textures that can be swapped
   */
  public static RetexturedQuads bake(ModelBaker baker, ResolvedModel model, TextureSlots textures, ModelState state, Collection<String> retextured) {
    QuadCollection normal = model.bakeTopGeometry(textures, baker, state);
    QuadCollection first = model.bakeTopGeometry(withTexture(model, retextured, FIRST_MARKER), baker, state);
    QuadCollection second = model.bakeTopGeometry(withTexture(model, retextured, SECOND_MARKER), baker, state);
    Set<BakedQuad> found = Collections.newSetFromMap(new IdentityHashMap<>());
    for (Direction side : SIDES) {
      List<BakedQuad> normalQuads = normal.getQuads(side);
      List<BakedQuad> firstQuads = first.getQuads(side);
      List<BakedQuad> secondQuads = second.getQuads(side);
      if (normalQuads.size() != firstQuads.size() || normalQuads.size() != secondQuads.size()) {
        Mantle.logger.error("Model {} baked to a different number of quads with its textures swapped, it will not be retextured", model.debugName());
        return new RetexturedQuads(normal, Set.of());
      }
      for (int i = 0; i < normalQuads.size(); i++) {
        if (firstQuads.get(i).materialInfo().sprite() != secondQuads.get(i).materialInfo().sprite()) {
          found.add(normalQuads.get(i));
        }
      }
    }
    return new RetexturedQuads(normal, found);
  }

  /** Gets the model's textures with the given ones all set to one texture */
  private static TextureSlots withTexture(ResolvedModel model, Collection<String> names, Identifier texture) {
    TextureSlots.Data.Builder builder = new TextureSlots.Data.Builder();
    Material material = new Material(texture);
    for (String name : names) {
      builder.addTexture(name, material);
    }
    // the first textures added win over later ones
    TextureSlots.Resolver resolver = new TextureSlots.Resolver().addLast(builder.build());
    for (ResolvedModel current = model; current != null; current = current.parent()) {
      resolver.addLast(current.wrapped().textureSlots());
    }
    return resolver.resolve(model);
  }

  /** Gets the quads as the model is written */
  public QuadCollection normal() {
    return normal;
  }

  /** Gets the quads with the swappable textures set to the texture of the given block. Safe to call from any thread. */
  public QuadCollection get(@Nullable Block block) {
    if (block == null || retextured.isEmpty()) {
      return normal;
    }
    QuadCollection quads = cache.get(block);
    if (quads == null) {
      quads = retexture(getTexture(block));
      cache.put(block, quads);
    }
    return quads;
  }

  /** Gets the texture a block is known by: the one its breaking particles use */
  public static TextureAtlasSprite getTexture(Block block) {
    return Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(block.defaultBlockState()).particleMaterial().sprite();
  }

  /** Makes the quads with the swappable textures set to the given one */
  private QuadCollection retexture(TextureAtlasSprite texture) {
    QuadCollection.Builder builder = new QuadCollection.Builder();
    for (Direction side : SIDES) {
      for (BakedQuad quad : normal.getQuads(side)) {
        if (retextured.contains(quad)) {
          quad = retexture(quad, texture);
        }
        if (side == null) {
          builder.addUnculledFace(quad);
        } else {
          builder.addCulledFace(side, quad);
        }
      }
    }
    return builder.build();
  }

  /** Moves a quad onto another texture */
  private static BakedQuad retexture(BakedQuad quad, TextureAtlasSprite texture) {
    BakedQuad.MaterialInfo info = quad.materialInfo();
    TextureAtlasSprite old = info.sprite();
    if (old == texture) {
      return quad;
    }
    BakedQuad.MaterialInfo newInfo = new BakedQuad.MaterialInfo(texture, info.layer(), info.itemRenderType(), info.itemGlintRenderType(), info.itemGlintSpecialRenderType(), info.tintIndex(), info.shadeDirectionOverride(), info.lightEmission());
    return new BakedQuad(
      quad.position0(), quad.position1(), quad.position2(), quad.position3(),
      moveUV(quad.packedUV0(), old, texture), moveUV(quad.packedUV1(), old, texture), moveUV(quad.packedUV2(), old, texture), moveUV(quad.packedUV3(), old, texture),
      quad.direction(), newInfo);
  }

  /** Moves a texture coordinate from its place on one texture to the same place on another */
  private static long moveUV(long packed, TextureAtlasSprite from, TextureAtlasSprite to) {
    float u = (UVPair.unpackU(packed) - from.getU0()) / (from.getU1() - from.getU0());
    float v = (UVPair.unpackV(packed) - from.getV0()) / (from.getV1() - from.getV0());
    return UVPair.pack(to.getU(u), to.getV(v));
  }
}
