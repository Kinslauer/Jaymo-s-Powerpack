package slimeknights.tconstruct.library.client.model.block;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import com.jaymostinkering.neo.client.extensions.common.IClientFluidTypeExtensions;
import com.jaymostinkering.neo.client.model.data.ModelData;
import com.jaymostinkering.neo.fluids.FluidStack;
import com.jaymostinkering.neo.fluids.FluidType;
import slimeknights.tconstruct.library.fluid.item.SimpleFluidContent;
import com.mojang.math.Transformation;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.client.model.loading.v1.CustomUnbakedBlockStateModel;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockModelRotation;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.block.dispatch.ModelState;
import net.minecraft.client.renderer.block.dispatch.SingleVariant;
import net.minecraft.client.renderer.block.dispatch.Variant;
import net.minecraft.client.renderer.item.CuboidItemModelWrapper;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.item.ModelRenderProperties;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ResolvedModel;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.client.resources.model.sprite.TextureSlots;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.Mth;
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
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.common.config.Config;
import slimeknights.tconstruct.library.client.model.ModelProperties;
import slimeknights.tconstruct.smeltery.block.component.ITankBlock;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.function.Predicate;

/**
 * Model of a tank with the fluid in it. Placed tanks have their fluid drawn by their block entity, unless the config
 * asks for it in the model or the model does (lanterns); the item form always draws it.
 *
 * <p>Used from a block state file in place of a plain variant:
 * <pre>{ "fabric:type": "tconstruct:tank", "model": "mod:block/tank", "fluid": { "from": [], "to": [], "increments": 16 } }</pre>
 * The item form is {@link Item}, used from an item definition.
 */
public class TankModel implements BlockStateModel {
  /** Model type ID */
  public static final Identifier ID = TConstruct.getResource("tank");

  private final BlockStateModel tank;
  private final Fluids fluids;
  private final boolean useAmbientOcclusion;
  /** If true, the fluid is always part of the model */
  private final boolean forceModelFluid;

  private TankModel(BlockStateModel tank, Fluids fluids, boolean useAmbientOcclusion, boolean forceModelFluid) {
    this.tank = tank;
    this.fluids = fluids;
    this.useAmbientOcclusion = useAmbientOcclusion;
    this.forceModelFluid = forceModelFluid;
  }

  /** Registers the block form of the model; called once at client start-up */
  public static void register() {
    CustomUnbakedBlockStateModel.register(ID, Unbaked.MAP_CODEC);
  }

  /** Gets the fluid to draw at the position, or null if there is none */
  @Nullable
  private Fluids.Key getFluid(BlockAndTintGetter level, BlockPos pos) {
    if ((forceModelFluid || Config.CLIENT.tankFluidModel.get()) && level.getBlockEntityRenderData(pos) instanceof ModelData data) {
      FluidStack fluid = data.get(ModelProperties.FLUID_STACK);
      if (fluid != null && !fluid.isEmpty()) {
        return fluids.key(fluid, Objects.requireNonNullElse(data.get(ModelProperties.TANK_CAPACITY), fluid.getAmount()));
      }
    }
    return null;
  }

  @Override
  public void collectParts(RandomSource random, List<BlockStateModelPart> output) {
    tank.collectParts(random, output);
  }

  @Override
  public void emitQuads(QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, Predicate<Direction> cullTest) {
    tank.emitQuads(emitter, level, pos, state, random, cullTest);
    Fluids.Key fluid = getFluid(level, pos);
    if (fluid != null) {
      Fluids.Built built = fluids.get(fluid);
      RetexturedQuads.emit(emitter, built.quads, cullTest, useAmbientOcclusion, built.color);
    }
  }

  private record GeometryKey(@Nullable Object tank, Fluids.Key fluid) {}

  @Nullable
  @Override
  public Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
    Object key = tank.createGeometryKey(level, pos, state, random);
    Fluids.Key fluid = getFluid(level, pos);
    return key == null || fluid == null ? key : new GeometryKey(key, fluid);
  }

  @Override
  public Material.Baked particleMaterial() {
    return tank.particleMaterial();
  }

  @Override
  public int materialFlags() {
    return tank.materialFlags();
  }

  /** Quads for each fluid at each height, made as they are first drawn */
  private static class Fluids {
    /** Fluids don't do equality over amount, so the height is kept beside it */
    private record Key(FluidVariant fluid, int increments) {}

    /**
     * Quads for a fluid
     * @param color  Color the quads are drawn in
     */
    private record Built(QuadCollection quads, int color, ItemQuads itemQuads, Vector3fc[] extents) {}

    private final IncrementalFluidCuboid cuboid;
    private final ModelState state;
    private final int tintIndex;
    private final Cache<Key,Built> cache = CacheBuilder.newBuilder().maximumSize(256).build();

    private Fluids(IncrementalFluidCuboid cuboid, ModelState state, int tintIndex) {
      this.cuboid = cuboid;
      this.state = state;
      this.tintIndex = tintIndex;
    }

    /** Gets the key for a fluid in a tank of the given size */
    private Key key(FluidStack fluid, int capacity) {
      int increments = cuboid.getIncrements();
      return new Key(fluid.toVariant(), Mth.clamp((int)((long)fluid.getAmount() * increments / Math.max(capacity, 1)), 1, increments));
    }

    /** Gets the quads for a fluid. Safe to call from any thread. */
    private Built get(Key key) {
      try {
        return cache.get(key, () -> {
          FluidStack stack = new FluidStack(key.fluid.getFluid(), FluidType.BUCKET_VOLUME, key.fluid.getComponentsPatch());
          QuadCollection quads = cuboid.bake(stack, key.increments, state, tintIndex);
          return new Built(quads, IClientFluidTypeExtensions.of(stack.getFluid()).getTintColor(stack), ItemQuads.split(quads.getAll()), CuboidItemModelWrapper.computeExtents(quads.getAll()));
        });
      } catch (ExecutionException e) {
        throw new IllegalStateException("Failed to make the fluid for a tank", e.getCause());
      }
    }
  }

  /**
   * Model before baking
   * @param variant          Model file and its rotation, as a plain block state variant has
   * @param fluid            Shape of the fluid
   * @param forceModelFluid  If true, the fluid is always part of the model
   */
  public record Unbaked(Variant variant, IncrementalFluidCuboid fluid, boolean forceModelFluid) implements CustomUnbakedBlockStateModel {
    /** Codec for the shape of the fluid */
    private static final Codec<IncrementalFluidCuboid> FLUID_CODEC = JsonMapCodec.of(IncrementalFluidCuboid::fromJson).codec();
    public static final MapCodec<Unbaked> MAP_CODEC = RecordCodecBuilder.mapCodec(inst -> inst.group(
      Variant.MAP_CODEC.forGetter(Unbaked::variant),
      FLUID_CODEC.fieldOf("fluid").forGetter(Unbaked::fluid),
      Codec.BOOL.optionalFieldOf("render_fluid_in_model", false).forGetter(Unbaked::forceModelFluid)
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
      return new TankModel(new SingleVariant(variant.bake(baker)), new Fluids(fluid, variant.modelState().asModelState(), -1),
                           baker.getModel(variant.modelLocation()).getTopAmbientOcclusion(), forceModelFluid);
    }
  }

  /**
   * Item form of the model, {@code tconstruct:tank} in an item definition: draws the block model with the fluid the
   * stack holds. Menus can use the shape of another model, with fewer sides, but the same textures.
   */
  public static class Item implements ItemModel {
    /** Quads of a model and how far they reach */
    private record Shape(ItemQuads quads, Vector3fc[] extents) {
      private static Shape of(QuadCollection quads) {
        return new Shape(ItemQuads.split(quads.getAll()), CuboidItemModelWrapper.computeExtents(quads.getAll()));
      }
    }

    private final Shape tank;
    private final Shape gui;
    @Nullable
    private final Fluids fluids;
    private final ModelRenderProperties properties;
    private final Matrix4fc transformation;

    private Item(Shape tank, Shape gui, @Nullable Fluids fluids, ModelRenderProperties properties, Matrix4fc transformation) {
      this.tank = tank;
      this.gui = gui;
      this.fluids = fluids;
      this.properties = properties;
      this.transformation = transformation;
    }

    @Override
    public void update(ItemStackRenderState output, ItemStack stack, ItemModelResolver resolver, ItemDisplayContext displayContext, @Nullable ClientLevel level, @Nullable ItemOwner owner, int seed) {
      output.appendModelIdentityElement(this);
      Shape shape = displayContext == ItemDisplayContext.GUI ? gui : tank;
      addLayer(output, stack, displayContext, shape.quads, shape.extents);

      SimpleFluidContent contents = fluids == null ? SimpleFluidContent.EMPTY : stack.getOrDefault(TinkerData.TANK, SimpleFluidContent.EMPTY);
      if (!contents.isEmpty()) {
        Fluids.Key key = fluids.key(contents.copy(), ITankBlock.getCapacity(stack.getItem()));
        Fluids.Built built = fluids.get(key);
        output.appendModelIdentityElement(key);
        output.setAnimated();
        addLayer(output, stack, displayContext, built.itemQuads, built.extents).tintLayers().add(built.color);
      }
    }

    /** Adds a layer with the given quads */
    private ItemStackRenderState.LayerRenderState addLayer(ItemStackRenderState output, ItemStack stack, ItemDisplayContext displayContext, ItemQuads quads, Vector3fc[] extents) {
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
     * @param gui             Model whose shape is used in menus, if not the same
     * @param fluid           Shape of the fluid, if the item can hold any
     * @param transformation  Transformation of the whole item
     */
    public record Unbaked(Identifier model, Optional<Identifier> gui, Optional<IncrementalFluidCuboid> fluid, Optional<Transformation> transformation) implements ItemModel.Unbaked {
      public static final MapCodec<Unbaked> MAP_CODEC = JsonMapCodec.of(Unbaked::fromJson);

      /** Reads the model from JSON */
      public static Unbaked fromJson(JsonObject json) {
        Optional<Transformation> transformation = Optional.empty();
        if (json.has("transformation")) {
          transformation = Optional.of(Transformation.EXTENDED_CODEC.parse(JsonOps.INSTANCE, json.get("transformation")).getOrThrow(JsonSyntaxException::new));
        }
        return new Unbaked(
          JsonHelper.getResourceLocation(json, "model"),
          json.has("gui") ? Optional.of(JsonHelper.getResourceLocation(json, "gui")) : Optional.empty(),
          json.has("fluid") ? Optional.of(IncrementalFluidCuboid.fromJson(GsonHelper.getAsJsonObject(json, "fluid"))) : Optional.empty(),
          transformation);
      }

      @Override
      public MapCodec<Unbaked> type() {
        return MAP_CODEC;
      }

      @Override
      public void resolveDependencies(Resolver resolver) {
        resolver.markDependency(model);
        gui.ifPresent(resolver::markDependency);
      }

      @Override
      public ItemModel bake(BakingContext context, Matrix4fc parent) {
        ModelBaker baker = context.blockModelBaker();
        ResolvedModel resolved = baker.getModel(model);
        TextureSlots textures = resolved.getTopTextureSlots();
        Shape tank = Shape.of(resolved.bakeTopGeometry(textures, baker, BlockModelRotation.IDENTITY));
        return new Item(tank,
                        gui.map(id -> Shape.of(baker.getModel(id).bakeTopGeometry(textures, baker, BlockModelRotation.IDENTITY))).orElse(tank),
                        fluid.map(cuboid -> new Fluids(cuboid, BlockModelRotation.IDENTITY, 0)).orElse(null),
                        ModelRenderProperties.fromResolvedModel(baker, resolved, textures), Transformation.compose(parent, transformation));
      }
    }
  }
}
