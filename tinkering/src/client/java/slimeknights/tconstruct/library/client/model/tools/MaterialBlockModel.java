package slimeknights.tconstruct.library.client.model.tools;

import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import com.jaymostinkering.neo.client.model.data.ModelData;
import com.mojang.math.Transformation;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.client.model.loading.v1.CustomUnbakedBlockStateModel;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockModelRotation;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.block.dispatch.ModelState;
import net.minecraft.client.renderer.block.dispatch.Variant;
import net.minecraft.client.renderer.item.CuboidItemModelWrapper;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.item.ModelRenderProperties;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ResolvedModel;
import net.minecraft.client.resources.model.SimpleModelWrapper;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.client.resources.model.sprite.TextureSlots;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4fc;
import org.joml.Vector3fc;
import slimeknights.mantle.client.model.util.ItemModelBase;
import slimeknights.mantle.client.model.util.JsonMapCodec;
import slimeknights.mantle.client.model.util.RetexturedQuads;
import slimeknights.mantle.util.JsonHelper;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.library.client.materials.MaterialRenderInfo.TintedSprite;
import slimeknights.tconstruct.library.client.materials.MaterialRenderInfoLoader;
import slimeknights.tconstruct.library.client.model.ModelProperties;
import slimeknights.tconstruct.library.materials.MaterialId;
import slimeknights.tconstruct.library.materials.MaterialVariantId;
import slimeknights.tconstruct.library.tools.part.IMaterialItem;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Block model with a texture that takes the look of a tool material, for blocks that are material items. The textures
 * for each material are named after the model's own texture, as those of tool parts are.
 *
 * <p>Used from a block state file in place of a plain variant, and from an item definition as {@link Item}:
 * <pre>{ "fabric:type": "tconstruct:material_block", "model": "mod:block/ingots", "material": "all" }</pre>
 */
public class MaterialBlockModel implements BlockStateModel {
  /** Model type ID */
  public static final Identifier ID = TConstruct.getResource("material_block");

  private final Shapes shapes;
  private final boolean useAmbientOcclusion;
  private final Material.Baked particle;
  private final BlockStateModelPart normal;

  private MaterialBlockModel(Shapes shapes, boolean useAmbientOcclusion, Material.Baked particle) {
    this.shapes = shapes;
    this.useAmbientOcclusion = useAmbientOcclusion;
    this.particle = particle;
    this.normal = new SimpleModelWrapper(shapes.quads.normal(), useAmbientOcclusion, particle);
  }

  /** Registers the block form of the model; called once at client start-up */
  public static void register() {
    CustomUnbakedBlockStateModel.register(ID, Unbaked.MAP_CODEC);
  }

  /** Gets the material at the position */
  private static MaterialVariantId getMaterial(BlockAndTintGetter level, BlockPos pos) {
    if (level.getBlockEntityRenderData(pos) instanceof ModelData data) {
      MaterialVariantId material = data.get(ModelProperties.MATERIAL);
      if (material != null) {
        return material;
      }
    }
    return MaterialId.UNKNOWN;
  }

  @Override
  public void collectParts(RandomSource random, List<BlockStateModelPart> output) {
    output.add(normal);
  }

  @Override
  public void emitQuads(QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, Predicate<Direction> cullTest) {
    Shapes.Built built = shapes.get(getMaterial(level, pos));
    RetexturedQuads.emit(emitter, shapes.rest, cullTest, useAmbientOcclusion, -1);
    RetexturedQuads.emit(emitter, built.quads, cullTest, useAmbientOcclusion, built.color);
  }

  @Override
  public Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
    return shapes.get(getMaterial(level, pos));
  }

  @Override
  public Material.Baked particleMaterial() {
    return particle;
  }

  @Override
  public Material.Baked particleMaterial(BlockAndTintGetter level, BlockPos pos, BlockState state) {
    return new Material.Baked(shapes.get(getMaterial(level, pos)).sprite, false);
  }

  @Override
  public int materialFlags() {
    return normal.materialFlags();
  }

  /** Quads for each material, made as they are first drawn */
  private static class Shapes {
    /** Quads for a material, and the color they are drawn in */
    private record Built(QuadCollection quads, int color, TextureAtlasSprite sprite, ItemQuads itemQuads) {}

    /** The whole model as written */
    private final RetexturedQuads quads;
    /** Quads that take the material */
    private final RetexturedQuads material;
    /** Quads that keep their look */
    private final QuadCollection rest;
    /** Texture the material's texture is named after */
    private final Material texture;
    private final int tintIndex;
    private final Map<MaterialVariantId,Built> cache = new ConcurrentHashMap<>();

    private Shapes(RetexturedQuads quads, Material texture, int tintIndex) {
      this.quads = quads;
      this.material = quads.onlyRetextured();
      this.rest = quads.withoutRetextured();
      this.texture = texture;
      this.tintIndex = tintIndex;
    }

    /** Gets the quads for a material. Safe to call from any thread. */
    private Built get(MaterialVariantId id) {
      return cache.computeIfAbsent(id, key -> {
        TintedSprite tinted = MaterialRenderInfoLoader.INSTANCE.getRenderInfo(key)
          .map(info -> info.getSprite(texture, ItemModelBase::getSprite))
          .orElseGet(() -> new TintedSprite(ItemModelBase.getSprite(texture), -1, 0));
        QuadCollection quads = material.get(tinted.sprite(), tintIndex, tinted.emissivity());
        return new Built(quads, tinted.color(), tinted.sprite(), ItemQuads.split(quads.getAll()));
      });
    }

    /** Bakes the model */
    private static Shapes bake(ModelBaker baker, ResolvedModel model, TextureSlots textures, ModelState state, String material, int tintIndex) {
      Material texture = textures.getMaterial(material);
      if (texture == null) {
        throw new IllegalArgumentException("Model " + model.debugName() + " has no texture " + material);
      }
      return new Shapes(RetexturedQuads.bake(baker, model, textures, state, List.of(material)), texture, tintIndex);
    }
  }

  /**
   * Model before baking
   * @param variant   Model file and its rotation, as a plain block state variant has
   * @param material  Name of the texture that takes the material
   */
  public record Unbaked(Variant variant, String material) implements CustomUnbakedBlockStateModel {
    public static final MapCodec<Unbaked> MAP_CODEC = RecordCodecBuilder.mapCodec(inst -> inst.group(
      Variant.MAP_CODEC.forGetter(Unbaked::variant),
      Codec.STRING.fieldOf("material").forGetter(Unbaked::material)
    ).apply(inst, Unbaked::new));

    @Override
    public MapCodec<Unbaked> codec() {
      return MAP_CODEC;
    }

    @Override
    public void resolveDependencies(Resolver resolver) {
      variant.resolveDependencies(resolver);
    }

    @Override
    public BlockStateModel bake(ModelBaker baker) {
      ResolvedModel model = baker.getModel(variant.modelLocation());
      TextureSlots textures = model.getTopTextureSlots();
      return new MaterialBlockModel(Shapes.bake(baker, model, textures, variant.modelState().asModelState(), material, -1), model.getTopAmbientOcclusion(), model.resolveParticleMaterial(textures, baker));
    }
  }

  /** Item form of the model, {@code tconstruct:material_block} in an item definition: takes the stack's material */
  public static class Item implements ItemModel {
    private final Shapes shapes;
    private final ItemQuads rest;
    private final Vector3fc[] extents;
    private final ModelRenderProperties properties;
    private final Matrix4fc transformation;

    private Item(Shapes shapes, ModelRenderProperties properties, Matrix4fc transformation) {
      this.shapes = shapes;
      this.rest = ItemQuads.split(shapes.rest.getAll());
      this.extents = CuboidItemModelWrapper.computeExtents(shapes.quads.normal().getAll());
      this.properties = properties;
      this.transformation = transformation;
    }

    @Override
    public void update(ItemStackRenderState output, ItemStack stack, ItemModelResolver resolver, ItemDisplayContext displayContext, @Nullable ClientLevel level, @Nullable ItemOwner owner, int seed) {
      MaterialVariantId material = IMaterialItem.getMaterialFromStack(stack).id();
      Shapes.Built built = shapes.get(material);
      output.appendModelIdentityElement(this);
      output.appendModelIdentityElement(material);
      if (!rest.all().isEmpty()) {
        addLayer(output, stack, displayContext, rest);
      }
      addLayer(output, stack, displayContext, built.itemQuads).tintLayers().add(built.color);
    }

    /** Adds a layer with the given quads */
    private ItemStackRenderState.LayerRenderState addLayer(ItemStackRenderState output, ItemStack stack, ItemDisplayContext displayContext, ItemQuads quads) {
      ItemStackRenderState.LayerRenderState layer = output.newLayer();
      ItemModelBase.applyFoil(output, layer, stack);
      layer.setExtents(() -> extents);
      layer.setLocalTransform(transformation);
      properties.applyToLayer(layer, displayContext);
      layer.setQuads(quads);
      return layer;
    }

    /**
     * Item model before baking
     * @param model           Block model to draw
     * @param transformation  Transformation of the whole item
     * @param material        Name of the texture that takes the material
     */
    public record Unbaked(Identifier model, Optional<Transformation> transformation, String material) implements ItemModel.Unbaked {
      public static final MapCodec<Unbaked> MAP_CODEC = JsonMapCodec.of(Unbaked::fromJson);

      /** Reads the model from JSON */
      public static Unbaked fromJson(JsonObject json) {
        Optional<Transformation> transformation = Optional.empty();
        if (json.has("transformation")) {
          transformation = Optional.of(Transformation.EXTENDED_CODEC.parse(JsonOps.INSTANCE, json.get("transformation")).getOrThrow(JsonSyntaxException::new));
        }
        return new Unbaked(JsonHelper.getResourceLocation(json, "model"), transformation, GsonHelper.getAsString(json, "material"));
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
        ModelBaker baker = context.blockModelBaker();
        ResolvedModel resolved = baker.getModel(model);
        TextureSlots textures = resolved.getTopTextureSlots();
        return new Item(Shapes.bake(baker, resolved, textures, BlockModelRotation.IDENTITY, material, 0), ModelRenderProperties.fromResolvedModel(baker, resolved, textures), Transformation.compose(parent, transformation));
      }
    }
  }
}
