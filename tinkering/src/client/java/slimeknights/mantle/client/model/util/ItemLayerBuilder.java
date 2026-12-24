package slimeknights.mantle.client.model.util;

import com.mojang.blaze3d.platform.Transparency;
import com.mojang.math.Quadrant;
import com.mojang.math.Transformation;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.client.renderer.block.dispatch.BlockModelRotation;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.cuboid.CuboidFace;
import net.minecraft.client.resources.model.cuboid.FaceBakery;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import slimeknights.mantle.util.ItemLayerPixels;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Collects the quads of a flat item made of stacked sprites, each sprite one pixel thick as the vanilla generated item
 * model draws them. Every sprite may have its own color, glow and placement.
 *
 * <p>Sprites are added top down, the sprite to show on top first, as Mantle and Tinkers' models always have. The built
 * quads are in drawing order, bottom sprite first, so later sprites draw over earlier ones at the same depth.
 *
 * <p>Colors are kept as tint layers: a baked quad carries no vertex color, so each colored sprite gets a tint index and
 * {@link Built#tints()} gives the colors to set on the item's render layer.
 */
public final class ItemLayerBuilder {
  private static final float MIN_Z = 7.5f;
  private static final float MAX_Z = 8.5f;
  /** Amount each side face's texture area is pulled in, so it never samples a neighboring pixel */
  private static final float UV_SHRINK = 0.1f;
  /** How far in front of the other sprites a masked texture is drawn, in pixels */
  private static final float MASK_OFFSET = 0.016f;
  private static final CuboidFace.UVs SOUTH_FACE_UVS = new CuboidFace.UVs(0, 0, 16, 16);
  private static final CuboidFace.UVs NORTH_FACE_UVS = new CuboidFace.UVs(16, 0, 0, 16);
  /** Quads built outside of model baking are few and short-lived, so nothing is shared between them */
  private static final ModelBaker.Interner NO_INTERNING = new ModelBaker.Interner() {
    @Override
    public Vector3fc vector(Vector3fc vector) {
      return vector;
    }

    @Override
    public BakedQuad.MaterialInfo materialInfo(BakedQuad.MaterialInfo material) {
      return material;
    }
  };

  /** Something added to the builder: either a sprite still to turn into quads, or finished quads */
  private record Group(@Nullable TextureAtlasSprite sprite, @Nullable TextureAtlasSprite mask, int tintIndex, int emissivity, @Nullable Transformation transform, boolean frontOnly, List<BakedQuad> quads) {}

  /** Everything added, top sprite first */
  private final List<Group> groups = new ArrayList<>();
  /** Color of each tint index */
  private final IntList tints = new IntArrayList();
  /** If true, a sprite with see through pixels was added */
  private boolean translucent = false;

  /**
   * Adds a color to the tint list
   * @param color  Color in ARGB format
   * @return  Tint index quads should use to get this color
   */
  public int addTint(int color) {
    int index = tints.indexOf(color);
    if (index == -1) {
      index = tints.size();
      tints.add(color);
    }
    return index;
  }

  /** Gets the tint index for a color, which is -1 for white as that needs no tinting */
  private int tintIndex(int color) {
    return color == -1 ? -1 : addTint(color);
  }

  /**
   * Adds all quads of a sprite: front, back and the edges of its opaque pixels
   * @param sprite      Sprite to draw
   * @param color       Color in ARGB format, -1 for no color
   * @param emissivity  Light the sprite gives off, 0 to 15
   * @param transform   Placement of the sprite, null to leave it filling the item
   */
  public void addSprite(TextureAtlasSprite sprite, int color, int emissivity, @Nullable Transformation transform) {
    translucent |= sprite.transparency().hasTranslucent();
    groups.add(new Group(sprite, null, tintIndex(color), emissivity, transform, false, List.of()));
  }

  /**
   * Adds all quads of a sprite using a tint index from {@link #addTint(int)}, for a color that is set as the item is drawn
   * @param sprite      Sprite to draw
   * @param tintIndex   Tint index, -1 for none
   * @param emissivity  Light the sprite gives off, 0 to 15
   * @param transform   Placement of the sprite, null to leave it filling the item
   */
  public void addTintedSprite(TextureAtlasSprite sprite, int tintIndex, int emissivity, @Nullable Transformation transform) {
    translucent |= sprite.transparency().hasTranslucent();
    groups.add(new Group(sprite, null, tintIndex, emissivity, transform, false, List.of()));
  }

  /**
   * Adds just the front quad of a sprite, for sprites that only show in menus
   * @param sprite      Sprite to draw
   * @param color       Color in ARGB format, -1 for no color
   * @param emissivity  Light the sprite gives off, 0 to 15
   * @param transform   Placement of the sprite, null to leave it filling the item
   */
  public void addFront(TextureAtlasSprite sprite, int color, int emissivity, @Nullable Transformation transform) {
    translucent |= sprite.transparency().hasTranslucent();
    groups.add(new Group(sprite, null, tintIndex(color), emissivity, transform, true, List.of()));
  }

  /**
   * Adds a texture cut to the shape of another sprite, as a fluid shown in the window of a bucket. Drawn a hair in front
   * of the other sprites, as the texture may come from another atlas and so cannot rely on drawing order.
   * @param mask        Sprite giving the shape, its opaque pixels are filled
   * @param texture     Texture to fill the shape with, stretched over the whole item
   * @param color       Color in ARGB format, -1 for no color
   * @param emissivity  Light the texture gives off, 0 to 15
   * @param transform   Placement of the sprite, null to leave it filling the item
   */
  public void addMasked(TextureAtlasSprite mask, TextureAtlasSprite texture, int color, int emissivity, @Nullable Transformation transform) {
    groups.add(new Group(texture, mask, tintIndex(color), emissivity, transform, false, List.of()));
  }

  /** Adds finished quads as one sprite. Any tint index they use must come from {@link #addTint(int)}. */
  public void addQuads(Collection<BakedQuad> quads) {
    if (!quads.isEmpty()) {
      groups.add(new Group(null, null, -1, 0, null, false, List.copyOf(quads)));
    }
  }

  /** Checks if nothing was added */
  public boolean isEmpty() {
    return groups.isEmpty();
  }

  /** Builds the final quad lists */
  public Built build() {
    // sprites at the same depth rely on being drawn in order, which only holds if all are drawn the same way
    Transparency transparency = translucent ? Transparency.TRANSLUCENT : Transparency.TRANSPARENT;
    List<List<BakedQuad>> built = new ArrayList<>(groups.size());
    // where sprites share an edge only the top one draws it: edges cut to different lengths don't line up exactly, so
    // both would show in stripes. Only sprites placed the same way can share edges
    Map<Transformation, ItemLayerPixels> pixels = new HashMap<>();
    for (Group group : groups) {
      List<BakedQuad> quads = group.quads;
      if (group.sprite != null) {
        if (group.mask != null) {
          quads = getMaskedQuads(group.mask, materialInfo(group.sprite, group.sprite.transparency(), group.tintIndex, group.emissivity), group.transform);
        } else {
          BakedQuad.MaterialInfo materialInfo = materialInfo(group.sprite, transparency, group.tintIndex, group.emissivity);
          if (group.frontOnly) {
            quads = List.of(transform(frontQuad(materialInfo), group.transform));
          } else {
            quads = getQuadsForSprite(group.sprite, materialInfo, group.transform, pixels.computeIfAbsent(group.transform == null ? Transformation.IDENTITY : group.transform, key -> new ItemLayerPixels()));
          }
        }
      }
      built.add(quads);
    }
    List<BakedQuad> all = new ArrayList<>();
    List<BakedQuad> front = new ArrayList<>();
    for (int i = built.size() - 1; i >= 0; i--) {
      for (BakedQuad quad : built.get(i)) {
        all.add(quad);
        if (quad.direction() == Direction.SOUTH) {
          front.add(quad);
        }
      }
    }
    Set<Vector3fc> extents = new HashSet<>();
    boolean animated = false;
    for (BakedQuad quad : all) {
      for (int vertex = 0; vertex < 4; vertex++) {
        extents.add(quad.position(vertex));
      }
      animated |= (quad.materialInfo().flags() & BakedQuad.FLAG_ANIMATED) != 0;
    }
    return new Built(ItemQuads.split(all), ItemQuads.split(front), tints.toIntArray(), extents.toArray(Vector3fc[]::new), animated);
  }

  /**
   * Result of {@link #build()}
   * @param all      Every quad, for showing the item in the world
   * @param front    Just the quads facing the viewer in a menu, where the rest are never seen
   * @param tints    Color for each tint index
   * @param extents  Corners of all quads, used to find the size of the item
   * @param animated If true, a texture in the quads is animated
   */
  public record Built(ItemQuads all, ItemQuads front, int[] tints, Vector3fc[] extents, boolean animated) {
    public static final Built EMPTY = new Built(ItemQuads.EMPTY, ItemQuads.EMPTY, new int[0], new Vector3fc[0], false);

    /** Checks if there is nothing to draw */
    public boolean isEmpty() {
      return extents.length == 0;
    }
  }


  /* Quad building */

  /** Makes the material info for a quad of the given sprite */
  public static BakedQuad.MaterialInfo materialInfo(TextureAtlasSprite sprite, Transparency transparency, int tintIndex, int emissivity) {
    return BakedQuad.MaterialInfo.of(new Material.Baked(sprite, false), transparency, tintIndex, null, emissivity);
  }

  /** Makes the quad covering the front of the item */
  private static BakedQuad frontQuad(BakedQuad.MaterialInfo materialInfo) {
    return FaceBakery.bakeQuad(NO_INTERNING, new Vector3f(0, 0, MIN_Z), new Vector3f(16, 16, MAX_Z), SOUTH_FACE_UVS, Quadrant.R0, materialInfo, Direction.SOUTH, BlockModelRotation.IDENTITY, null);
  }

  /** Finds which pixels of a sprite are opaque in any of its frames, as a row by row array */
  private static boolean[] opaquePixels(SpriteContents contents) {
    int width = contents.width();
    int height = contents.height();
    boolean[] opaque = new boolean[width * height];
    contents.getUniqueFrames().forEach(frame -> {
      for (int y = 0; y < height; y++) {
        for (int x = 0; x < width; x++) {
          if (!contents.isTransparent(frame, x, y)) {
            opaque[y * width + x] = true;
          }
        }
      }
    });
    return opaque;
  }

  /**
   * Gets all quads for the given sprite
   * @param sprite      Sprite to draw
   * @param tintIndex   Tint index for the quads, -1 for none
   * @param emissivity  Light the sprite gives off, 0 to 15
   * @param transform   Placement of the sprite, null to leave it filling the item
   * @return  List of quads
   */
  public static List<BakedQuad> getQuadsForSprite(TextureAtlasSprite sprite, int tintIndex, int emissivity, @Nullable Transformation transform) {
    return getQuadsForSprite(sprite, materialInfo(sprite, sprite.transparency(), tintIndex, emissivity), transform, null);
  }

  /**
   * Gets the front and back quads of a texture cut to the shape of a mask, one strip for each run of opaque mask pixels
   * @param mask          Sprite giving the shape
   * @param materialInfo  Texture and settings of the quads
   * @param transform     Placement of the sprite, null to leave it filling the item
   * @return  List of quads
   */
  public static List<BakedQuad> getMaskedQuads(TextureAtlasSprite mask, BakedQuad.MaterialInfo materialInfo, @Nullable Transformation transform) {
    SpriteContents contents = mask.contents();
    int width = contents.width();
    int height = contents.height();
    boolean[] opaque = opaquePixels(contents);
    float xScale = 16f / width;
    float yScale = 16f / height;
    List<BakedQuad> quads = new ArrayList<>();
    Vector3f from = new Vector3f();
    Vector3f to = new Vector3f();
    for (int y = 0; y < height; y++) {
      int start = -1;
      for (int x = 0; x <= width; x++) {
        boolean filled = x < width && opaque[y * width + x];
        if (filled && start == -1) {
          start = x;
        } else if (!filled && start != -1) {
          float minU = start * xScale;
          float maxU = x * xScale;
          float minV = y * yScale;
          float maxV = (y + 1) * yScale;
          from.set(minU, 16 - maxV, MIN_Z - MASK_OFFSET);
          to.set(maxU, 16 - minV, MAX_Z + MASK_OFFSET);
          quads.add(FaceBakery.bakeQuad(NO_INTERNING, from, to, new CuboidFace.UVs(minU, minV, maxU, maxV), Quadrant.R0, materialInfo, Direction.SOUTH, BlockModelRotation.IDENTITY, null));
          quads.add(FaceBakery.bakeQuad(NO_INTERNING, from, to, new CuboidFace.UVs(maxU, minV, minU, maxV), Quadrant.R0, materialInfo, Direction.NORTH, BlockModelRotation.IDENTITY, null));
          start = -1;
        }
      }
    }
    return transform(quads, transform);
  }

  /**
   * Gets all quads for the given sprite
   * @param sprite        Sprite to draw
   * @param materialInfo  Texture and settings of the quads
   * @param transform     Placement of the sprite, null to leave it filling the item
   * @param pixels        Pixels filled by the sprites above this one, which draw no edges here. This sprite's pixels are added to it. Null to draw every edge
   * @return  List of quads
   */
  private static List<BakedQuad> getQuadsForSprite(TextureAtlasSprite sprite, BakedQuad.MaterialInfo materialInfo, @Nullable Transformation transform, @Nullable ItemLayerPixels pixels) {
    List<BakedQuad> quads = new ArrayList<>();
    Vector3f from = new Vector3f(0, 0, MIN_Z);
    Vector3f to = new Vector3f(16, 16, MAX_Z);
    quads.add(frontQuad(materialInfo));
    quads.add(FaceBakery.bakeQuad(NO_INTERNING, from, to, NORTH_FACE_UVS, Quadrant.R0, materialInfo, Direction.NORTH, BlockModelRotation.IDENTITY, null));

    // side faces: every edge between an opaque pixel and a clear one, joined into strips along each row and column
    SpriteContents contents = sprite.contents();
    int width = contents.width();
    int height = contents.height();
    boolean[] opaque = opaquePixels(contents);
    boolean[] covered = new boolean[width * height];
    if (pixels != null) {
      for (int y = 0; y < height; y++) {
        for (int x = 0; x < width; x++) {
          covered[y * width + x] = pixels.get(x, y, width, height);
        }
      }
      // an animated sprite hides the edges below by its first frame
      for (int y = 0; y < height; y++) {
        for (int x = 0; x < width; x++) {
          if (!contents.isTransparent(0, x, y)) {
            pixels.set(x, y, width, height);
          }
        }
      }
    }
    float xScale = 16f / width;
    float yScale = 16f / height;
    // edges facing up and down run along rows
    for (int y = 0; y < height; y++) {
      for (int above = 0; above < 2; above++) {
        boolean up = above == 0;
        int neighborY = up ? y - 1 : y + 1;
        int start = -1;
        for (int x = 0; x <= width; x++) {
          boolean edge = x < width && !covered[y * width + x] && opaque[y * width + x] && (neighborY < 0 || neighborY >= height || !opaque[neighborY * width + x]);
          if (edge && start == -1) {
            start = x;
          } else if (!edge && start != -1) {
            float faceY = 16 - (up ? y : y + 1) * yScale;
            from.set(start * xScale, faceY, MIN_Z);
            to.set(x * xScale, faceY, MAX_Z);
            CuboidFace.UVs uvs = new CuboidFace.UVs((start + UV_SHRINK) * xScale, (y + UV_SHRINK) * yScale, (x - UV_SHRINK) * xScale, (y + 1 - UV_SHRINK) * yScale);
            quads.add(FaceBakery.bakeQuad(NO_INTERNING, from, to, uvs, Quadrant.R0, materialInfo, up ? Direction.UP : Direction.DOWN, BlockModelRotation.IDENTITY, null));
            start = -1;
          }
        }
      }
    }
    // edges facing left and right run along columns
    for (int x = 0; x < width; x++) {
      for (int side = 0; side < 2; side++) {
        boolean left = side == 0;
        int neighborX = left ? x - 1 : x + 1;
        int start = -1;
        for (int y = 0; y <= height; y++) {
          boolean edge = y < height && !covered[y * width + x] && opaque[y * width + x] && (neighborX < 0 || neighborX >= width || !opaque[y * width + neighborX]);
          if (edge && start == -1) {
            start = y;
          } else if (!edge && start != -1) {
            float faceX = (left ? x : x + 1) * xScale;
            from.set(faceX, 16 - y * yScale, MIN_Z);
            to.set(faceX, 16 - start * yScale, MAX_Z);
            CuboidFace.UVs uvs = new CuboidFace.UVs((x + UV_SHRINK) * xScale, (start + UV_SHRINK) * yScale, (x + 1 - UV_SHRINK) * xScale, (y - UV_SHRINK) * yScale);
            quads.add(FaceBakery.bakeQuad(NO_INTERNING, from, to, uvs, Quadrant.R0, materialInfo, left ? Direction.WEST : Direction.EAST, BlockModelRotation.IDENTITY, null));
            start = -1;
          }
        }
      }
    }
    return transform(quads, transform);
  }

  /** Moves a list of quads by the given transformation */
  public static List<BakedQuad> transform(List<BakedQuad> quads, @Nullable Transformation transform) {
    if (transform == null || transform == Transformation.IDENTITY) {
      return quads;
    }
    List<BakedQuad> moved = new ArrayList<>(quads.size());
    for (BakedQuad quad : quads) {
      moved.add(transform(quad, transform));
    }
    return moved;
  }

  /** Moves a quad by the given transformation. The transformation may move and scale but not turn the quad, as its facing is kept. */
  public static BakedQuad transform(BakedQuad quad, @Nullable Transformation transform) {
    if (transform == null || transform == Transformation.IDENTITY) {
      return quad;
    }
    return transform(quad, transform.getMatrix(), quad.direction());
  }

  /** Moves a quad by the given matrix, giving it a new facing */
  public static BakedQuad transform(BakedQuad quad, Matrix4fc matrix, Direction direction) {
    return new BakedQuad(
      matrix.transformPosition(quad.position0(), new Vector3f()),
      matrix.transformPosition(quad.position1(), new Vector3f()),
      matrix.transformPosition(quad.position2(), new Vector3f()),
      matrix.transformPosition(quad.position3(), new Vector3f()),
      quad.packedUV0(), quad.packedUV1(), quad.packedUV2(), quad.packedUV3(),
      direction, quad.materialInfo());
  }
}
