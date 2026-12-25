package slimeknights.mantle.client.model.util;

import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.renderer.block.dispatch.BlockModelRotation;
import net.minecraft.client.renderer.block.dispatch.ModelState;
import net.minecraft.client.resources.model.cuboid.CuboidModelElement;
import net.minecraft.client.resources.model.cuboid.UnbakedCuboidGeometry;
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
import java.util.function.Predicate;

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
    return bake(baker, model, textures, state, Set.of(), retextured);
  }

  /**
   * Bakes a model for retexturing
   * @param uvLocked  Indexes of the elements whose texture stays put when the model is rotated, whatever the state says
   */
  public static RetexturedQuads bake(ModelBaker baker, ResolvedModel model, TextureSlots textures, ModelState state, Set<Integer> uvLocked, Collection<String> retextured) {
    QuadCollection normal = bakeGeometry(baker, model, textures, state, uvLocked);
    if (retextured.isEmpty()) {
      return new RetexturedQuads(normal, Set.of());
    }
    QuadCollection first = bakeGeometry(baker, model, withTexture(model, retextured, FIRST_MARKER), state, uvLocked);
    QuadCollection second = bakeGeometry(baker, model, withTexture(model, retextured, SECOND_MARKER), state, uvLocked);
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

  /** Bakes the model's elements, with the texture of the given ones locked in place */
  private static QuadCollection bakeGeometry(ModelBaker baker, ResolvedModel model, TextureSlots textures, ModelState state, Set<Integer> uvLocked) {
    if (uvLocked.isEmpty() || !(state instanceof BlockModelRotation rotation) || !(model.getTopGeometry() instanceof UnbakedCuboidGeometry(List<CuboidModelElement> elements))) {
      return model.bakeTopGeometry(textures, baker, state);
    }
    QuadCollection.Builder builder = new QuadCollection.Builder();
    for (int i = 0; i < elements.size(); i++) {
      addAll(builder, UnbakedCuboidGeometry.bake(List.of(elements.get(i)), textures, baker, uvLocked.contains(i) ? rotation.withUvLock() : state, model));
    }
    return builder.build();
  }

  /** Adds all quads to the builder, keeping their sides */
  private static void addAll(QuadCollection.Builder builder, QuadCollection quads) {
    for (Direction side : SIDES) {
      for (BakedQuad quad : quads.getQuads(side)) {
        add(builder, side, quad);
      }
    }
  }

  /** Adds a quad to the builder on the given side */
  public static void add(QuadCollection.Builder builder, @Nullable Direction side, BakedQuad quad) {
    if (side == null) {
      builder.addUnculledFace(quad);
    } else {
      builder.addCulledFace(side, quad);
    }
  }

  /** Gets the model's textures with the given ones all set to one texture */
  public static TextureSlots withTexture(ResolvedModel model, Collection<String> names, Identifier texture) {
    return withTexture(model, names, new Material(texture));
  }

  /** Gets the model's textures with the given ones all set to one texture */
  public static TextureSlots withTexture(ResolvedModel model, Collection<String> names, Material material) {
    TextureSlots.Data.Builder builder = new TextureSlots.Data.Builder();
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

  /** Takes the swappable quads out into a model of their own, all of whose quads can be swapped */
  public RetexturedQuads onlyRetextured() {
    QuadCollection quads = filter(true);
    Set<BakedQuad> all = Collections.newSetFromMap(new IdentityHashMap<>());
    all.addAll(quads.getAll());
    return new RetexturedQuads(quads, all);
  }

  /** Takes out the quads that are swappable in another bake of the same model with other textures */
  public RetexturedQuads without(RetexturedQuads other) {
    QuadCollection.Builder builder = new QuadCollection.Builder();
    Set<BakedQuad> kept = Collections.newSetFromMap(new IdentityHashMap<>());
    for (Direction side : SIDES) {
      List<BakedQuad> quads = normal.getQuads(side);
      List<BakedQuad> otherQuads = other.normal.getQuads(side);
      for (int i = 0; i < quads.size(); i++) {
        BakedQuad quad = quads.get(i);
        if (!other.retextured.contains(otherQuads.get(i))) {
          add(builder, side, quad);
          if (retextured.contains(quad)) {
            kept.add(quad);
          }
        }
      }
    }
    return new RetexturedQuads(builder.build(), kept);
  }

  /** Gets the quads that keep their texture */
  public QuadCollection withoutRetextured() {
    return filter(false);
  }

  /** Gets the quads that are, or are not, swappable */
  private QuadCollection filter(boolean swappable) {
    QuadCollection.Builder builder = new QuadCollection.Builder();
    for (Direction side : SIDES) {
      for (BakedQuad quad : normal.getQuads(side)) {
        if (retextured.contains(quad) == swappable) {
          add(builder, side, quad);
        }
      }
    }
    return builder.build();
  }

  /**
   * Makes the quads with the swappable textures set to the given one
   * @param tintIndex  Index of the tint for the swapped quads, -1 for none
   * @param light      Light the swapped quads give off, from 0 to 15
   */
  public QuadCollection get(TextureAtlasSprite texture, int tintIndex, int light) {
    BakedQuad.MaterialInfo info = BakedQuad.MaterialInfo.of(new Material.Baked(texture, false), texture.contents().transparency(), tintIndex, null, light);
    QuadCollection.Builder builder = new QuadCollection.Builder();
    for (Direction side : SIDES) {
      for (BakedQuad quad : normal.getQuads(side)) {
        add(builder, side, retextured.contains(quad) ? retexture(quad, info) : quad);
      }
    }
    return builder.build();
  }

  /** Draws the quads in the world in the given ARGB color, which multiplies the texture */
  public static void emit(QuadEmitter emitter, QuadCollection quads, Predicate<Direction> cullTest, boolean ambientOcclusion, int color) {
    for (Direction side : SIDES) {
      if (side != null && cullTest.test(side)) {
        continue;
      }
      for (BakedQuad quad : quads.getQuads(side)) {
        emitter.fromBakedQuad(quad);
        emitter.cullFace(side);
        emitter.ambientOcclusion(ambientOcclusion ? TriState.DEFAULT : TriState.FALSE);
        if (color != -1) {
          emitter.multiplyColor(color);
        }
        emitter.emit();
      }
    }
  }

  /** Makes the quads with the swappable textures set to the given one */
  private QuadCollection retexture(TextureAtlasSprite texture) {
    QuadCollection.Builder builder = new QuadCollection.Builder();
    for (Direction side : SIDES) {
      for (BakedQuad quad : normal.getQuads(side)) {
        if (retextured.contains(quad)) {
          quad = retexture(quad, texture);
        }
        add(builder, side, quad);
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
    return retexture(quad, newInfo);
  }

  /** Moves a quad onto another texture */
  private static BakedQuad retexture(BakedQuad quad, BakedQuad.MaterialInfo newInfo) {
    TextureAtlasSprite old = quad.materialInfo().sprite();
    TextureAtlasSprite texture = newInfo.sprite();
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
