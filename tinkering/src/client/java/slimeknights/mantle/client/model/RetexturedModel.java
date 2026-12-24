package slimeknights.mantle.client.model;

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
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.block.dispatch.Variant;
import net.minecraft.client.renderer.item.CuboidItemModelWrapper;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.item.ModelRenderProperties;
import net.minecraft.client.renderer.block.dispatch.BlockModelRotation;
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
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4fc;
import org.joml.Vector3fc;
import slimeknights.mantle.Mantle;
import slimeknights.mantle.client.model.util.ItemModelBase;
import slimeknights.mantle.client.model.util.JsonMapCodec;
import slimeknights.mantle.client.model.util.RetexturedQuads;
import slimeknights.mantle.data.loadable.primitive.StringLoadable;
import slimeknights.mantle.util.JsonHelper;
import slimeknights.mantle.util.RetexturedHelper;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Block model of which some textures follow a block chosen per placed block, such as a table whose legs take the planks
 * it was crafted from. The block's block entity names the block through {@link RetexturedHelper#BLOCK_PROPERTY} in its
 * render data.
 *
 * <p>Used from a block state file in place of a plain variant:
 * <pre>{ "fabric:type": "mantle:retextured", "model": "mod:block/table", "y": 90, "retextured": ["leg"] }</pre>
 * The item form is {@link Item}, used from an item definition.
 */
public class RetexturedModel implements BlockStateModel {
  public static final Identifier ID = Mantle.getResource("retextured");

  private final RetexturedQuads quads;
  private final boolean useAmbientOcclusion;
  private final Material.Baked particle;
  /** Part drawn when the block names no texture */
  private final BlockStateModelPart normal;
  /** Parts for each block already asked for */
  private final Map<Block, BlockStateModelPart> parts = new ConcurrentHashMap<>();

  private RetexturedModel(RetexturedQuads quads, boolean useAmbientOcclusion, Material.Baked particle) {
    this.quads = quads;
    this.useAmbientOcclusion = useAmbientOcclusion;
    this.particle = particle;
    this.normal = new SimpleModelWrapper(quads.normal(), useAmbientOcclusion, particle);
  }

  /** Registers the block and item forms of the model; called once at client start-up */
  public static void register() {
    CustomUnbakedBlockStateModel.register(ID, Unbaked.MAP_CODEC);
  }

  /** Gets the block named in the render data at the position, or null if none is */
  @Nullable
  public static Block getTexture(BlockAndTintGetter level, BlockPos pos) {
    if (level.getBlockEntityRenderData(pos) instanceof ModelData data) {
      Block block = data.get(RetexturedHelper.BLOCK_PROPERTY);
      if (block != null && block != Blocks.AIR) {
        return block;
      }
    }
    return null;
  }

  /** Gets the part to draw for the given texture block */
  private BlockStateModelPart getPart(@Nullable Block texture) {
    if (texture == null) {
      return normal;
    }
    BlockStateModelPart part = parts.get(texture);
    if (part == null) {
      part = new SimpleModelWrapper(quads.get(texture), useAmbientOcclusion, particle);
      parts.put(texture, part);
    }
    return part;
  }

  @Override
  public void collectParts(RandomSource random, List<BlockStateModelPart> output) {
    output.add(normal);
  }

  @Override
  public void emitQuads(QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, Predicate<Direction> cullTest) {
    getPart(getTexture(level, pos)).emitQuads(emitter, cullTest);
  }

  @Override
  public Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
    return getPart(getTexture(level, pos));
  }

  @Override
  public Material.Baked particleMaterial() {
    return particle;
  }

  @Override
  public int materialFlags() {
    return normal.materialFlags();
  }

  /**
   * Model before baking
   * @param variant     Model file and its rotation, as a plain block state variant has
   * @param retextured  Names of the textures that follow the chosen block
   * @param uvLocked    Indexes of the elements whose texture stays put as the block is turned
   */
  public record Unbaked(Variant variant, List<String> retextured, List<Integer> uvLocked) implements CustomUnbakedBlockStateModel {
    public static final MapCodec<Unbaked> MAP_CODEC = RecordCodecBuilder.mapCodec(inst -> inst.group(
      Variant.MAP_CODEC.forGetter(Unbaked::variant),
      Codec.STRING.listOf().fieldOf("retextured").forGetter(Unbaked::retextured),
      Codec.INT.listOf().optionalFieldOf("uvlock_elements", List.of()).forGetter(Unbaked::uvLocked)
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
      RetexturedQuads quads = RetexturedQuads.bake(baker, model, textures, variant.modelState().asModelState(), Set.copyOf(uvLocked), retextured);
      return new RetexturedModel(quads, model.getTopAmbientOcclusion(), model.resolveParticleMaterial(textures, baker));
    }
  }

  /**
   * Item form of the model, {@code mantle:retextured} in an item definition: draws the block model with the textures
   * named in {@code retextured} set to the block the stack names.
   */
  public static class Item implements ItemModel {
    private final RetexturedQuads quads;
    private final ModelRenderProperties properties;
    private final Matrix4fc transformation;
    private final Vector3fc[] extents;
    /** Quads for each block already asked for */
    private final Map<Block, ItemQuads> cache = new ConcurrentHashMap<>();
    private final ItemQuads normal;

    private Item(RetexturedQuads quads, ModelRenderProperties properties, Matrix4fc transformation) {
      this.quads = quads;
      this.properties = properties;
      this.transformation = transformation;
      this.extents = CuboidItemModelWrapper.computeExtents(quads.normal().getAll());
      this.normal = ItemQuads.split(quads.normal().getAll());
    }

    @Override
    public void update(ItemStackRenderState output, ItemStack stack, ItemModelResolver resolver, ItemDisplayContext displayContext, @Nullable ClientLevel level, @Nullable ItemOwner owner, int seed) {
      Block texture = RetexturedHelper.getTexture(stack);
      ItemQuads itemQuads = normal;
      if (texture != Blocks.AIR) {
        itemQuads = cache.get(texture);
        if (itemQuads == null) {
          itemQuads = ItemQuads.split(quads.get(texture).getAll());
          cache.put(texture, itemQuads);
        }
      }
      output.appendModelIdentityElement(this);
      output.appendModelIdentityElement(texture);
      ItemStackRenderState.LayerRenderState layer = output.newLayer();
      ItemModelBase.applyFoil(output, layer, stack);
      layer.setExtents(() -> extents);
      layer.setLocalTransform(transformation);
      properties.applyToLayer(layer, displayContext);
      layer.setQuads(itemQuads);
    }

    /**
     * Item model before baking
     * @param model           Block model to draw
     * @param transformation  Transformation of the whole item
     * @param retextured      Names of the textures that follow the chosen block
     */
    public record Unbaked(Identifier model, Optional<Transformation> transformation, List<String> retextured) implements ItemModel.Unbaked {
      public static final MapCodec<Unbaked> MAP_CODEC = JsonMapCodec.of(Unbaked::fromJson);

      /** Reads the model from JSON */
      public static Unbaked fromJson(JsonObject json) {
        Optional<Transformation> transformation = Optional.empty();
        if (json.has("transformation")) {
          transformation = Optional.of(Transformation.EXTENDED_CODEC.parse(JsonOps.INSTANCE, json.get("transformation")).getOrThrow(JsonSyntaxException::new));
        }
        return new Unbaked(JsonHelper.getResourceLocation(json, "model"), transformation, JsonHelper.parseList(json, "retextured", StringLoadable.DEFAULT));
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
        RetexturedQuads quads = RetexturedQuads.bake(baker, resolved, textures, BlockModelRotation.IDENTITY, retextured);
        return new Item(quads, ModelRenderProperties.fromResolvedModel(baker, resolved, textures), Transformation.compose(parent, transformation));
      }
    }
  }
}
