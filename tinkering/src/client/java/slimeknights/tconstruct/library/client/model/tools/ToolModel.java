package slimeknights.tconstruct.library.client.model.tools;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.google.common.collect.ImmutableList;
import com.google.gson.JsonObject;
import slimeknights.tconstruct.library.TinkerItemDisplays;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.util.Mth;
import com.google.gson.JsonArray;
import com.google.gson.JsonSyntaxException;
import com.mojang.math.Axis;
import com.mojang.math.Transformation;
import com.mojang.serialization.MapCodec;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.resources.Identifier;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec2;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import slimeknights.mantle.client.render.RenderItem;
import slimeknights.mantle.client.model.util.ItemLayerBuilder;
import slimeknights.mantle.client.model.util.ItemModelBase;
import slimeknights.mantle.client.model.util.JsonMapCodec;
import slimeknights.mantle.data.loadable.Loadable;
import slimeknights.mantle.data.loadable.Loadables;
import slimeknights.mantle.util.JsonHelper;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.client.materials.MaterialRenderInfo.TintedSprite;
import slimeknights.tconstruct.library.client.materials.MaterialRenderInfoLoader;
import slimeknights.tconstruct.library.client.modifiers.ModifierModelMap;
import slimeknights.tconstruct.library.client.modifiers.ModifierModelMapManager;
import slimeknights.tconstruct.library.client.modifiers.model.ModifierModel;
import slimeknights.tconstruct.library.json.TinkerLoadables;
import slimeknights.tconstruct.library.materials.MaterialVariantId;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierId;
import slimeknights.tconstruct.library.tools.component.ModifierEntries;
import slimeknights.tconstruct.library.tools.component.SetComponent;
import slimeknights.tconstruct.library.tools.component.SimpleItemContent;
import slimeknights.tconstruct.library.tools.component.ToolMaterials;
import slimeknights.tconstruct.library.tools.stack.ToolStack;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import javax.annotation.Nullable;
import java.util.BitSet;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.function.Function;

/**
 * Item model type handling all tools, both multipart and non.
 *
 * <p>The textures and the way the tool is held come from a model JSON: each part is a texture named after the part,
 * with {@code large_} before the name for the double size texture of a large tool. The quads of each mix of materials
 * and modifiers are made the first time such a tool is drawn and kept in a cache. Resource reloads make a new model,
 * which starts with an empty cache.
 */
public class ToolModel implements ItemModel {
  /** Item model type ID */
  public static final Identifier ID = TConstruct.getResource("tool");
  /** Set of transform types that make tools render small */
  private static final BitSet SMALL_TOOL_TYPES = new BitSet();
  /** Helper to fetch the item component from JSON */
  private static final Loadable<DataComponentType<SimpleItemContent>> COMPONENT_LOADABLE = TinkerLoadables.componentWithCodec(SimpleItemContent.CODEC, "item content");
  /** Sprite getter for quads made as the tool is drawn */
  private static final Function<Material, TextureAtlasSprite> SPRITE_GETTER = ItemModelBase::getSprite;

  /** Registers a new small tool transform type */
  public static synchronized void registerSmallTool(ItemDisplayContext type) {
    SMALL_TOOL_TYPES.set(type.ordinal());
  }

  private final ItemModelBase base;
  /** List of tool parts in this model */
  private final List<ToolPart> toolParts;
  /** Placement of the double size textures of a large tool, null if the tool is not large */
  @Nullable
  private final Transformation largeTransforms;
  /** List of modifier models to read for this tool. Separate from the tool model for the sake of reuse. */
  private final List<Identifier> modifierMaps;
  /** Component on the tool holding the ammo to show, null to show none */
  @Nullable
  private final DataComponentType<SimpleItemContent> ammoComponent;
  /** Placement of the ammo on the small tool, on the large tool, and in the left hand. Null to use the previous in that order. */
  @Nullable
  private final Matrix4fc smallAmmoTransforms, largeAmmoTransforms, leftAmmoTransforms;
  /** Placement of the tool while it flies as a projectile, null to use the item frame placement */
  @Nullable
  private final ItemTransform thrown;

  /** Modifier models for this tool, found the first time a tool is drawn as they load beside the models */
  @Nullable
  private ModifierModelMap modifierModels;
  /** Quads of each tool seen */
  @Nullable
  private Cache<ToolCacheKey, BakedTool> cache;

  private ToolModel(ItemModelBase base, List<ToolPart> toolParts, @Nullable Transformation largeTransforms, List<Identifier> modifierMaps,
                    @Nullable DataComponentType<SimpleItemContent> ammoComponent, @Nullable Matrix4fc smallAmmoTransforms, @Nullable Matrix4fc largeAmmoTransforms, @Nullable Matrix4fc leftAmmoTransforms, @Nullable ItemTransform thrown) {
    this.thrown = thrown;
    this.base = base;
    this.toolParts = toolParts;
    this.largeTransforms = largeTransforms;
    this.modifierMaps = modifierMaps;
    this.ammoComponent = ammoComponent;
    this.smallAmmoTransforms = smallAmmoTransforms;
    this.largeAmmoTransforms = largeAmmoTransforms;
    this.leftAmmoTransforms = leftAmmoTransforms;
  }

  /**
   * Quads of one tool
   * @param small  Quads at normal size, used in menus and in small tool contexts like casting blocks
   * @param large  Quads for all other places, same as small if the tool is not large
   */
  private record BakedTool(ItemLayerBuilder.Built small, ItemLayerBuilder.Built large) {
    // tools are told apart by instance, which is far faster than comparing every quad
    @Override
    public boolean equals(Object obj) {
      return this == obj;
    }

    @Override
    public int hashCode() {
      return System.identityHashCode(this);
    }
  }

  /** Simple data class to cache built tool modifiers, contains everything unique in the textures */
  private record ToolCacheKey(ToolMaterials materials, List<Object> modifierData) {}

  @Override
  public void update(ItemStackRenderState output, ItemStack stack, ItemModelResolver resolver, ItemDisplayContext displayContext, @Nullable ClientLevel level, @Nullable ItemOwner owner, int seed) {
    ModifierModelMap modifierModels = this.modifierModels;
    Cache<ToolCacheKey, BakedTool> cache = this.cache;
    if (modifierModels == null || cache == null) {
      this.modifierModels = modifierModels = ModifierModelMapManager.INSTANCE.getModelsForTool(SPRITE_GETTER, modifierMaps);
      this.cache = cache = CacheBuilder
        .newBuilder()
        // ensure we can display every single tool that shows in JEI, plus a couple extra
        .maximumSize(Math.max(64, MaterialRenderInfoLoader.INSTANCE.getAllRenderInfos().size() * 3L / 2))
        .build();
    }

    // use material IDs for the sake of internal rendering materials
    ToolMaterials materials = ToolMaterials.get(stack);
    ToolStackView tool = ToolStack.from(stack);

    // build the cache key for the modifiers, based on what the modifier requests
    // for many, it is just the modifier entry, but they can have more complex keys if needed
    ImmutableList.Builder<Object> builder = ImmutableList.builder();
    if (!modifierModels.isEmpty()) {
      ModifierEntries modifiers = tool.getCraftedModifiers();
      SetComponent<ModifierId> hidden = SetComponent.get(tool, TinkerData.INVISIBLE_MODIFIERS);
      for (ModifierEntry entry : modifiers) {
        ModifierId id = entry.id();
        if (!hidden.contains(id)) {
          ModifierModel model = modifierModels.get(id);
          if (model != null) {
            Object cacheKey = model.getCacheKey(tool, entry);
            if (cacheKey != null) {
              builder.add(cacheKey);
            }
          }
        }
      }
      for (ModifierModel model : modifierModels.constant().values()) {
        Object cacheKey = model.getCacheKey(tool, ModifierEntry.EMPTY);
        if (cacheKey != null) {
          builder.add(cacheKey);
        }
      }
    }

    BakedTool baked;
    try {
      ModifierModelMap models = modifierModels;
      baked = cache.get(new ToolCacheKey(materials, builder.build()), () -> build(materials, tool, models));
    } catch (ExecutionException e) {
      TConstruct.LOG.error("Failed to get tool model from cache", e);
      return;
    }

    // large quads are for hands and the world; menus, small tool contexts and blocks that show tools small (melter,
    // casting table and basin, the smeltery) take the small quads
    boolean small = displayContext == ItemDisplayContext.GUI || RenderItem.isReadingSmall() || (!displayContext.leftHand() && SMALL_TOOL_TYPES.get(displayContext.ordinal()));
    output.appendModelIdentityElement(baked);
    ItemStackRenderState.LayerRenderState layer = base.addLayer(output, stack, displayContext, small ? baked.small : baked.large);
    // NeoForge let Tinkers give thrown tools a display context of their own; here it is the item frame context on a projectile
    if (thrown != null && displayContext == TinkerItemDisplays.THROWN && owner instanceof Projectile) {
      layer.setItemTransform(thrown);
    }

    // ammo is drawn as the ammo item itself, moved onto the tool
    if (ammoComponent != null) {
      SimpleItemContent ammo = tool.getOrDefault(ammoComponent, SimpleItemContent.EMPTY);
      if (!ammo.isEmpty()) {
        Matrix4fc ammoTransforms = smallAmmoTransforms;
        if (!small && largeAmmoTransforms != null) {
          ammoTransforms = largeAmmoTransforms;
        }
        if (displayContext.leftHand() && leftAmmoTransforms != null) {
          ammoTransforms = leftAmmoTransforms;
        }
        if (ammoTransforms != null) {
          addAmmo(output, ammo.copy(), resolver, displayContext, level, owner, seed, ammoTransforms);
        }
      }
    }
  }

  /** Adds the layers of the ammo item to the tool, held and placed as part of the tool */
  private void addAmmo(ItemStackRenderState output, ItemStack ammo, ItemModelResolver resolver, ItemDisplayContext displayContext, @Nullable ClientLevel level, @Nullable ItemOwner owner, int seed, Matrix4fc ammoTransforms) {
    boolean oversized = output.isOversizedInGui();
    int start = output.activeLayerCount;
    resolver.appendItemLayers(output, ammo, displayContext, level, owner, seed);
    output.setOversizedInGui(oversized);
    ItemTransform itemTransform = base.properties().transforms().getTransform(displayContext);
    for (int i = start; i < output.activeLayerCount; i++) {
      ItemStackRenderState.LayerRenderState layer = output.layers[i];
      layer.setItemTransform(itemTransform);
      // the ammo keeps its own local transform, applied before it is moved onto the tool
      layer.localTransform.mulLocal(ammoTransforms);
    }
  }

  /** Makes the quads of the given tool */
  private BakedTool build(ToolMaterials materials, ToolStackView tool, ModifierModelMap modifierModels) {
    // small model is used in GUIs (though that will be filtered to just front faces) and in small tool contexts like casting blocks
    ItemLayerBuilder smallQuads = new ItemLayerBuilder();
    // large model is used in all other places
    ItemLayerBuilder largeQuads = largeTransforms != null ? new ItemLayerBuilder() : null;

    // the builder takes sprites top down, so modifiers go first
    if (!modifierModels.isEmpty()) {
      addModifierQuads(modifierModels, tool, smallQuads, Transformation.IDENTITY, false);
      // if we have a large model, that means we will fetch models twice, once for large then again for small
      if (largeQuads != null) {
        addModifierQuads(modifierModels, tool, largeQuads, largeTransforms, true);
      }
    }

    // add quads for all parts
    for (int i = toolParts.size() - 1; i >= 0; i--) {
      ToolPart part = toolParts.get(i);

      // part with materials
      if (part.hasMaterials()) {
        // start by fetching the material we are rendering at this position, will be unknown on invalid tools
        MaterialVariantId material = materials.get(part.index()).id();
        // need full quads for both as small is directly rendered in a few non-GUI cases
        TintedSprite sprite = MaterialModel.getMaterialSprite(SPRITE_GETTER, base.getTexture(part.getName(false)), material);
        smallQuads.addSprite(sprite.sprite(), sprite.color(), sprite.emissivity(), null);
        if (largeQuads != null) {
          sprite = MaterialModel.getMaterialSprite(SPRITE_GETTER, base.getTexture(part.getName(true)), material);
          largeQuads.addSprite(sprite.sprite(), sprite.color(), sprite.emissivity(), largeTransforms);
        }
      } else {
        // part without materials
        smallQuads.addSprite(SPRITE_GETTER.apply(base.getTexture(part.getName(false))), -1, 0, null);
        if (largeQuads != null) {
          largeQuads.addSprite(SPRITE_GETTER.apply(base.getTexture(part.getName(true))), -1, 0, largeTransforms);
        }
      }
    }
    ItemLayerBuilder.Built small = smallQuads.build();
    return new BakedTool(small, largeQuads != null ? largeQuads.build() : small);
  }

  /**
   * adds quads for relevant modifiers
   * @param modifierModels  Map of modifier models
   * @param tool            Tool instance
   * @param quads           Builder for the quads
   * @param transforms      Transforms to apply
   * @param isLarge         If true, the quads are for a large tool
   */
  private static void addModifierQuads(ModifierModelMap modifierModels, ToolStackView tool, ItemLayerBuilder quads, Transformation transforms, boolean isLarge) {
    // reversed order as the builder takes the top sprite first
    List<ModifierEntry> modifiers = tool.getCraftedModifiers().modifiers();
    if (!modifiers.isEmpty()) {
      SetComponent<ModifierId> hidden = SetComponent.get(tool, TinkerData.INVISIBLE_MODIFIERS);
      for (int i = modifiers.size() - 1; i >= 0; i--) {
        ModifierEntry entry = modifiers.get(i);
        ModifierId modifier = entry.id();
        if (!hidden.contains(modifier)) {
          ModifierModel model = modifierModels.get(modifier);
          if (model != null) {
            model.addQuads(tool, entry, SPRITE_GETTER, transforms, isLarge, quads);
          }
        }
      }
    }
    // iterate the constant in order of key (already reverse alphabetical)
    for (ModifierModel model : modifierModels.sortedConstant()) {
      model.addQuads(tool, ModifierEntry.EMPTY, SPRITE_GETTER, transforms, isLarge, quads);
    }
  }

  /**
   * Data class for a single tool part
   */
  public record ToolPart(String name, int index) {
    /** Default tool part instance for breakable textures */
    public static final ToolPart DEFAULT = new ToolPart("tool", -1);
    /** Default tool part list if one is not defined */
    public static final List<ToolPart> DEFAULT_PARTS = List.of(DEFAULT);

    /**
     * If true, this part has material variants
     */
    public boolean hasMaterials() {
      return index >= 0;
    }

    /**
     * Gets the name for this part
     * @param isLarge  If true, rendering a large tool
     * @return Texture name for this part
     */
    public String getName(boolean isLarge) {
      if (isLarge) {
        return "large_" + name;
      }
      return name;
    }

    /**
     * Reads a part from JSON
     */
    public static ToolPart read(JsonObject json) {
      String name = GsonHelper.getAsString(json, "name");
      int index = GsonHelper.getAsInt(json, "index", -1);
      return new ToolPart(name, index);
    }
  }

  /** Reads a placement written like a display entry of a model: degrees, sixteenths of a block, scale */
  private static ItemTransform readDisplay(JsonObject json) {
    Vector3f rotation = readVector(json, "rotation", 0);
    Vector3f translation = readVector(json, "translation", 0).mul(0.0625f);
    translation.set(Mth.clamp(translation.x, -5, 5), Mth.clamp(translation.y, -5, 5), Mth.clamp(translation.z, -5, 5));
    Vector3f scale = readVector(json, "scale", 1);
    scale.set(Mth.clamp(scale.x, -4, 4), Mth.clamp(scale.y, -4, 4), Mth.clamp(scale.z, -4, 4));
    return new ItemTransform(rotation, translation, scale);
  }

  /** Reads three numbers, or the same default for each when the key is absent */
  private static Vector3f readVector(JsonObject json, String key, float defaultValue) {
    if (!json.has(key)) {
      return new Vector3f(defaultValue);
    }
    JsonArray array = GsonHelper.getAsJsonArray(json, key);
    if (array.size() != 3) {
      throw new JsonSyntaxException("Expected 3 " + key + " values, found " + array.size());
    }
    return new Vector3f(GsonHelper.convertToFloat(array.get(0), key), GsonHelper.convertToFloat(array.get(1), key), GsonHelper.convertToFloat(array.get(2), key));
  }

  /** Gets an offset from JSON, or the default value if absent */
  private static Vec2 getOffset(JsonObject parent, String key) {
    if (parent.has(key)) {
      return MaterialModel.getVec2(parent, key);
    }
    return Vec2.ZERO;
  }

  /**
   * Item model before baking
   * @param model            Model JSON giving the textures and how the tool is held
   * @param transformation   Transformation of the whole item
   * @param toolParts        List of tool parts in this model
   * @param isLarge          If true, this is a large tool and uses double resolution textures in hand
   * @param offset           Pixels to move the large textures by
   * @param modifierMaps     List of modifier models to read for this tool
   * @param ammoComponent    Component on the tool holding the ammo to show, null to show none
   * @param flipAmmo         If true, flips the ammo horizontally, as most bows have opposite orientation from ammo
   * @param leftAmmo         If true, left handed models should have the ammo shifted to the left
   * @param smallAmmoOffset  Offset to apply to ammo quads for the small model
   * @param largeAmmoOffset  Offset to apply to ammo quads for the large model
   * @param thrown           Placement of the tool while it flies as a projectile, in the form of a model's display entry
   */
  public record Unbaked(Identifier model, Optional<Transformation> transformation, List<ToolPart> toolParts, boolean isLarge, Vec2 offset, List<Identifier> modifierMaps,
                        @Nullable DataComponentType<SimpleItemContent> ammoComponent, boolean flipAmmo, boolean leftAmmo, Vec2 smallAmmoOffset, Vec2 largeAmmoOffset, Optional<ItemTransform> thrown) implements ItemModel.Unbaked {
    public static final MapCodec<Unbaked> MAP_CODEC = JsonMapCodec.of(Unbaked::fromJson);

    /** Reads the model from JSON */
    public static Unbaked fromJson(JsonObject json) {
      Identifier model = JsonHelper.getResourceLocation(json, "model");
      // default is just a single part named tool, no material
      List<ToolPart> parts = ToolPart.DEFAULT_PARTS;
      if (json.has("parts")) {
        parts = JsonHelper.parseList(json, "parts", ToolPart::read);
        if (parts.isEmpty()) {
          parts = ToolPart.DEFAULT_PARTS;
        }
      }
      boolean isLarge = GsonHelper.getAsBoolean(json, "large", false);
      Vec2 offset = getOffset(json, "large_offset");
      // modifier root fetching
      List<Identifier> modifierMaps = List.of();
      if (json.has("modifier_maps")) {
        modifierMaps = JsonHelper.parseList(json, "modifier_maps", Loadables.RESOURCE_LOCATION);
      }
      // fetch data related to ammo display
      DataComponentType<SimpleItemContent> ammoComponent = null;
      Vec2 smallAmmoOffset = Vec2.ZERO;
      Vec2 largeAmmoOffset = Vec2.ZERO;
      boolean flipAmmo = false;
      boolean leftAmmo = false;
      if (json.has("ammo")) {
        JsonObject ammo = GsonHelper.getAsJsonObject(json, "ammo");
        ammoComponent = COMPONENT_LOADABLE.getIfPresent(ammo, "component");
        flipAmmo = GsonHelper.getAsBoolean(ammo, "flip", false);
        leftAmmo = GsonHelper.getAsBoolean(ammo, "left", false);
        // large has an offset for both models
        if (isLarge) {
          if (!ammo.has("small_offset") && !ammo.has("large_offset")) {
            throw new JsonSyntaxException("Ammo must either have a small or large offset provided");
          }
          smallAmmoOffset = getOffset(ammo, "small_offset");
          largeAmmoOffset = getOffset(ammo, "large_offset");
        } else {
          // no large is just a single offset, and is required
          smallAmmoOffset = MaterialModel.getVec2(ammo, "offset");
        }
      }
      Optional<ItemTransform> thrown = Optional.empty();
      if (json.has("thrown")) {
        thrown = Optional.of(readDisplay(GsonHelper.getAsJsonObject(json, "thrown")));
      }
      return new Unbaked(model, MaterialModel.readTransformation(json), parts, isLarge, offset, modifierMaps, ammoComponent, flipAmmo, leftAmmo, smallAmmoOffset, largeAmmoOffset, thrown);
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
      // particles come from the last part, as that is the one drawn on top
      String[] particles = new String[toolParts.size()];
      for (int i = 0; i < particles.length; i++) {
        particles[i] = toolParts.get(particles.length - 1 - i).name();
      }
      ItemModelBase base = ItemModelBase.resolve(context, model, parent, transformation, particles);

      // build transforms for various states
      // large tools are stretched in X and Y by 200%, and get a special offset
      Transformation largeTransforms = isLarge ? new Transformation(new Vector3f((offset.x - 8) / 32, (-offset.y - 8) / 32, 0), null, new Vector3f(2, 2, 1), null) : null;
      // arrow quads are flipped, and also shifted
      Matrix4fc smallAmmoTransforms = null;
      Matrix4fc largeAmmoTransforms = null;
      Matrix4fc leftAmmoTransforms = null;
      if (ammoComponent != null) {
        // flipping rotates it 180 degrees, but because the origin is 0,0 instead of 0.5,0,5 it gets shifted
        Quaternionf ammoRotation = flipAmmo ? Axis.YP.rotationDegrees(-180) : null;
        float flipOffset = flipAmmo ? 1 : 0;

        // left if requested is based on either small or right, reusing a variable allows us to keep the one that ended up used.
        Vector3f translation = new Vector3f(
          smallAmmoOffset.x / 16 + flipOffset,
          -smallAmmoOffset.y / 16,
          1f / 16 + flipOffset
        );
        smallAmmoTransforms = ammoMatrix(base, translation, ammoRotation);
        if (isLarge) {
          translation = new Vector3f(
            (offset.x/2 + largeAmmoOffset.x + 4f) / 16 + flipOffset,
            (-offset.y/2 - largeAmmoOffset.y + 4f) / 16,
            1f / 16 + flipOffset
          );
          largeAmmoTransforms = ammoMatrix(base, translation, ammoRotation);
        }
        // if we want left ammo, it copies whichever is the most recent from the two offsets
        if (leftAmmo) {
          translation = new Vector3f(translation);
          translation.z = -1f / 16 + flipOffset;
          leftAmmoTransforms = ammoMatrix(base, translation, ammoRotation);
        }
      }
      return new ToolModel(base, toolParts, largeTransforms, modifierMaps, ammoComponent, smallAmmoTransforms, largeAmmoTransforms, leftAmmoTransforms, thrown.orElse(null));
    }

    /** Makes the matrix placing ammo on the tool, after the transformation of the tool itself */
    private static Matrix4fc ammoMatrix(ItemModelBase base, Vector3f translation, @Nullable Quaternionf rotation) {
      return new Matrix4f(base.transformation()).mul(new Transformation(translation, rotation, null, null).getMatrix());
    }
  }
}
