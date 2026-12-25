package slimeknights.tconstruct.library.client.model.block;

import com.google.gson.JsonObject;
import com.jaymostinkering.neo.client.extensions.common.IClientFluidTypeExtensions;
import com.jaymostinkering.neo.fluids.FluidStack;
import com.mojang.math.Quadrant;
import lombok.Getter;
import net.minecraft.client.renderer.block.dispatch.ModelState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.cuboid.CuboidFace;
import net.minecraft.client.resources.model.cuboid.FaceBakery;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.GsonHelper;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import slimeknights.mantle.client.model.util.ItemModelBase;
import slimeknights.mantle.client.render.FluidCuboid;

import java.util.Map;
import java.util.Map.Entry;

/** Extension of {@link FluidCuboid} which supports being scaled by the fluid amount, used in tank models. */
@Getter
public class IncrementalFluidCuboid extends FluidCuboid {
  /** Hands back what it is given: the shared instances of model baking are gone by the time a fluid is drawn */
  private static final ModelBaker.Interner NO_INTERNER = new ModelBaker.Interner() {
    @Override
    public Vector3fc vector(Vector3fc vector) {
      return vector;
    }

    @Override
    public BakedQuad.MaterialInfo materialInfo(BakedQuad.MaterialInfo material) {
      return material;
    }
  };

  private final int increments;
  @SuppressWarnings("WeakerAccess")
  public IncrementalFluidCuboid(Vector3f from, Vector3f to, Map<Direction,FluidFace> faces, int increments) {
    super(from, to, faces);
    this.increments = increments;
  }

  /**
   * Makes the quads for the fluid. They are not colored, the fluid's color goes on as they are drawn.
   * @param fluid      Fluid to draw
   * @param amount     Height of the fluid, out of {@link #getIncrements()}
   * @param state      Rotation of the model
   * @param tintIndex  Index of the tint for the quads, -1 for none
   */
  public QuadCollection bake(FluidStack fluid, int amount, ModelState state, int tintIndex) {
    // set cube height based on stack amount
    Vector3f from = getFrom();
    Vector3f to = getTo();
    // gas renders upside down
    float minY = from.y();
    float maxY = to.y();
    if (fluid.getFluidType().isLighterThanAir()) {
      from = new Vector3f(from);
      from.y = maxY + (amount * (minY - maxY) / increments);
    } else {
      to = new Vector3f(to);
      to.y = minY + (amount * (maxY - minY) / increments);
    }

    IClientFluidTypeExtensions attributes = IClientFluidTypeExtensions.of(fluid.getFluid());
    int light = fluid.getFluidType().getLightLevel(fluid);
    BakedQuad.MaterialInfo still = materialInfo(attributes.getStillTexture(fluid), tintIndex, light);
    BakedQuad.MaterialInfo flowing = null;
    QuadCollection.Builder builder = new QuadCollection.Builder();
    for (Entry<Direction, FluidFace> entry : this.getFaces().entrySet()) {
      Direction side = entry.getKey();
      FluidFace face = entry.getValue();
      BakedQuad.MaterialInfo material = still;
      if (face.isFlowing()) {
        if (flowing == null) {
          flowing = materialInfo(attributes.getFlowingTexture(fluid), tintIndex, light);
        }
        material = flowing;
      }
      builder.addUnculledFace(FaceBakery.bakeQuad(NO_INTERNER, from, to, getFaceUvs(from, to, side, face.rotation(), face.isFlowing() ? 0.5f : 1f), Quadrant.parseJson(face.rotation()), material, side, state, null));
    }
    return builder.build();
  }

  /** Gets the drawing settings for a fluid texture */
  private static BakedQuad.MaterialInfo materialInfo(Identifier texture, int tintIndex, int light) {
    TextureAtlasSprite sprite = ItemModelBase.getSprite(new Material(texture));
    return BakedQuad.MaterialInfo.of(new Material.Baked(sprite, false), sprite.contents().transparency(), tintIndex, null, light);
  }

  /**
   * Creates a block part UV based on the given block dimensions
   * @param from      Block start position
   * @param to        Block end position
   * @param side      Block side
   * @param rotation  Side rotation
   * @param scale     UV scale, set to 0.5 for flowing fluids
   * @return  Texture coordinates
   */
  private static CuboidFace.UVs getFaceUvs(Vector3f from, Vector3f to, Direction side, int rotation, float scale) {
    // first, translate from and to into texture coords
    float u1, u2, v1, v2;
    switch (side) {
      case DOWN -> {
        u1 = from.x(); v1 = 16f - to.z();
        u2 = to.x();   v2 = 16f - from.z();
      }
      case UP -> {
        u1 = from.x(); v1 = from.z();
        u2 = to.x();   v2 = to.z();
      }
      default -> {
        u1 = 16f - to.x();   v1 = 16f - to.y();
        u2 = 16f - from.x(); v2 = 16f - from.y();
      }
      case SOUTH -> {
        u1 = from.x(); v1 = 16f - to.y();
        u2 = to.x();   v2 = 16f - from.y();
      }
      case WEST -> {
        u1 = from.z(); v1 = 16f - to.y();
        u2 = to.z();   v2 = 16f - from.y();
      }
      case EAST -> {
        u1 = 16f - to.z();   v1 = 16f - to.y();
        u2 = 16f - from.z(); v2 = 16f - from.y();
      }
    }
    // cycle coords so they line up with the relevant block part
    // 0:   u1, v1, u2, v2
    // 90:  v1, u2, v2, u1
    // 180: u2, v2, u1, v1
    // 270: v2, u1, v1, u2
    // swapping 1 and 2 requies 16-x for swap
    if (rotation >= 180) {
      float temp = v1;
      v1 = 16f - v2;
      v2 = 16f - temp;
    }
    // flip U at 90 or 180
    if (rotation == 90 || rotation == 180) {
      float temp = u1;
      u1 = 16f - u2;
      u2 = 16f - temp;
    }
    // rotations need swapped UV
    if ((rotation % 180) == 90) {
      return new CuboidFace.UVs(v1 * scale, u1 * scale, v2 * scale, u2 * scale);
    }
    return new CuboidFace.UVs(u1 * scale, v1 * scale, u2 * scale, v2 * scale);
  }

  /**
   * Creates a new scalable fluid cuboid from JSON
   * @param json  Fluid JSON object
   * @return  Scalable fluid cuboid
   */
  public static IncrementalFluidCuboid fromJson(JsonObject json) {
    FluidCuboid base = FluidCuboid.LOADABLE.deserialize(json);
    int increments = GsonHelper.getAsInt(json, "increments");
    return new IncrementalFluidCuboid(base.getFrom(), base.getTo(), base.getFaces(), increments);
  }
}
