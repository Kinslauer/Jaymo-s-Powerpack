package slimeknights.tconstruct.library.client.model.tools;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonSyntaxException;
import com.mojang.math.Transformation;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.resources.Identifier;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec2;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import slimeknights.mantle.client.model.util.ItemLayerBuilder;
import slimeknights.mantle.client.model.util.ItemModelBase;
import slimeknights.mantle.client.model.util.JsonMapCodec;
import slimeknights.mantle.util.JsonHelper;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.library.client.materials.MaterialRenderInfo;
import slimeknights.tconstruct.library.client.materials.MaterialRenderInfo.TintedSprite;
import slimeknights.tconstruct.library.client.materials.MaterialRenderInfoLoader;
import slimeknights.tconstruct.library.materials.MaterialVariantId;
import slimeknights.tconstruct.library.tools.part.IMaterialItem;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Item model type for an item with material texture variants, such as tool parts. Used only for single material items,
 * {@link ToolModel} is used for multi-material items.
 *
 * <p>The texture is {@code texture} of the model JSON. The quads of each material are made the first time an item of
 * that material is drawn and kept until resources reload, which makes a new model.
 */
public class MaterialModel implements ItemModel {
  /** Item model type ID */
  public static final Identifier ID = TConstruct.getResource("material");

  private final ItemModelBase base;
  /** Base texture, the material adds its suffix */
  private final Material texture;
  /** If null, uses the material of the stack */
  @Nullable
  private final MaterialVariantId material;
  /** Placement of the texture on the item, null to fill it */
  @Nullable
  private final Transformation transform;
  /** Quads for each material seen */
  private final Map<MaterialVariantId, ItemLayerBuilder.Built> cache = new ConcurrentHashMap<>();

  private MaterialModel(ItemModelBase base, @Nullable MaterialVariantId material, @Nullable Transformation transform) {
    this.base = base;
    this.texture = base.getTexture("texture");
    this.material = material;
    this.transform = transform;
  }

  @Override
  public void update(ItemStackRenderState output, ItemStack stack, ItemModelResolver resolver, ItemDisplayContext displayContext, @Nullable ClientLevel level, @Nullable ItemOwner owner, int seed) {
    MaterialVariantId variant = material != null ? material : IMaterialItem.getMaterialFromStack(stack).id();
    output.appendModelIdentityElement(this);
    output.appendModelIdentityElement(variant);
    base.addLayer(output, stack, displayContext, cache.computeIfAbsent(variant, this::build));
  }

  /** Makes the quads for the given material */
  private ItemLayerBuilder.Built build(MaterialVariantId variant) {
    TintedSprite sprite = getMaterialSprite(ItemModelBase::getSprite, texture, variant);
    ItemLayerBuilder builder = new ItemLayerBuilder();
    builder.addSprite(sprite.sprite(), sprite.color(), sprite.emissivity(), transform);
    return builder.build();
  }

  /**
   * Gets the tinted sprite info for the given material
   * @param spriteGetter  Sprite getter instance
   * @param texture       Base texture
   * @param material      Material variant
   * @return  Tinted sprite or fallback
   */
  @SuppressWarnings("OptionalIsPresent")
  public static TintedSprite getMaterialSprite(Function<Material, TextureAtlasSprite> spriteGetter, Material texture, MaterialVariantId material) {
    // if the base material is non-null, try to find the sprite for that material
    // first, find a render info
    Optional<MaterialRenderInfo> optional = MaterialRenderInfoLoader.INSTANCE.getRenderInfo(material);
    if (optional.isPresent()) {
      return optional.get().getSprite(texture, spriteGetter);
    }
    return new TintedSprite(spriteGetter.apply(texture), -1, 0);
  }

  /** Makes the placement for a texture moved by the given number of pixels, null if it is not moved */
  @Nullable
  public static Transformation offsetTransform(Vec2 offset) {
    if (Vec2.ZERO.equals(offset)) {
      return null;
    }
    // divide by 16 to convert from pixels to base values
    // negate Y as positive is up for transforms but down for pixels
    return new Transformation(new Vector3f(offset.x / 16, -offset.y / 16, 0), null, null, null);
  }

  /**
   * Item model before baking
   * @param model           Model JSON giving the texture and how the item is held
   * @param transformation  Transformation of the whole item
   * @param material        Fixed material, if null uses the material of the stack
   * @param offset          Pixels to move the texture by
   */
  public record Unbaked(Identifier model, Optional<Transformation> transformation, @Nullable MaterialVariantId material, Vec2 offset) implements ItemModel.Unbaked {
    public static final MapCodec<Unbaked> MAP_CODEC = JsonMapCodec.of(Unbaked::fromJson);

    /** Reads the model from JSON */
    public static Unbaked fromJson(JsonObject json) {
      Identifier model = JsonHelper.getResourceLocation(json, "model");
      // static material can be defined, if unset uses dynamic material
      MaterialVariantId material = null;
      if (json.has("material")) {
        material = MaterialVariantId.LOADABLE.getIfPresent(json, "material");
      }
      Vec2 offset = Vec2.ZERO;
      if (json.has("offset")) {
        offset = getVec2(json, "offset");
      }
      return new Unbaked(model, readTransformation(json), material, offset);
    }

    @Override
    public MapCodec<Unbaked> type() {
      return MAP_CODEC;
    }

    @Override
    public void resolveDependencies(Resolver resolver) {
      resolver.markDependency(model);
    }

    @Override
    public ItemModel bake(BakingContext context, Matrix4fc parent) {
      return new MaterialModel(ItemModelBase.resolve(context, model, parent, transformation, "texture"), material, offsetTransform(offset));
    }
  }


  /* Helpers */

  /** Reads the optional transformation of an item model, as vanilla item model types have */
  public static Optional<Transformation> readTransformation(JsonObject json) {
    if (json.has("transformation")) {
      return Optional.of(Transformation.EXTENDED_CODEC.parse(JsonOps.INSTANCE, json.get("transformation")).getOrThrow(JsonSyntaxException::new));
    }
    return Optional.empty();
  }

  /**
   * Converts a JSON float array to the specified object
   * @param json    JSON object
   * @param name    Name of the array in the object to fetch
   * @return  Vector3f of data
   * @throws JsonParseException  If there is no array or the length is wrong
   */
  public static Vec2 getVec2(JsonObject json, String name) {
    JsonArray array = GsonHelper.getAsJsonArray(json, name);
    if (array.size() != 2) {
      throw new JsonParseException("Expected " + 2 + " " + name + " values, found: " + array.size());
    }
    float[] vec = new float[2];
    for(int i = 0; i < 2; ++i) {
      vec[i] = GsonHelper.convertToFloat(array.get(i), name + "[" + i + "]");
    }
    return new Vec2(vec[0], vec[1]);
  }
}
