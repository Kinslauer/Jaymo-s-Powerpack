package slimeknights.tconstruct.library.client.model.block;

import com.jaymostinkering.neo.client.extensions.common.IClientFluidTypeExtensions;
import com.jaymostinkering.neo.client.model.data.ModelData;
import com.jaymostinkering.neo.fluids.FluidStack;
import com.jaymostinkering.neo.fluids.FluidType;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.client.model.loading.v1.CustomUnbakedBlockStateModel;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.block.dispatch.ModelState;
import net.minecraft.client.renderer.block.dispatch.Variant;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ResolvedModel;
import net.minecraft.client.resources.model.SimpleModelWrapper;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.client.resources.model.sprite.TextureSlots;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import slimeknights.mantle.client.model.RetexturedModel;
import slimeknights.mantle.client.model.util.ItemModelBase;
import slimeknights.mantle.client.model.util.RetexturedQuads;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.library.client.model.ModelProperties;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Block model that shows the fluid its block entity names, such as the window of a smeltery controller, and may take
 * some textures from a block as {@link RetexturedModel} does.
 *
 * <p>Used from a block state file in place of a plain variant:
 * <pre>{ "fabric:type": "tconstruct:fluid_texture", "model": "mod:block/controller", "fluids": ["fluid"], "retextured": ["bricks"] }</pre>
 */
public class FluidTextureModel implements BlockStateModel {
  /** Model type ID */
  public static final Identifier ID = TConstruct.getResource("fluid_texture");

  /** Quads that show the fluid */
  private final RetexturedQuads fluid;
  /** The rest of the model */
  private final RetexturedQuads body;
  private final boolean useAmbientOcclusion;
  private final Material.Baked particle;
  /** Model as written, drawn away from the world */
  private final BlockStateModelPart normal;
  /** Fluid quads for each fluid already asked for */
  private final Map<FluidVariant,BuiltFluid> fluids = new ConcurrentHashMap<>();

  /** Fluid quads and the color they are drawn in */
  private record BuiltFluid(QuadCollection quads, int color) {}

  private FluidTextureModel(RetexturedQuads fluid, RetexturedQuads body, QuadCollection normal, boolean useAmbientOcclusion, Material.Baked particle) {
    this.fluid = fluid;
    this.body = body;
    this.useAmbientOcclusion = useAmbientOcclusion;
    this.particle = particle;
    this.normal = new SimpleModelWrapper(normal, useAmbientOcclusion, particle);
  }

  /** Registers the model; called once at client start-up */
  public static void register() {
    CustomUnbakedBlockStateModel.register(ID, Unbaked.MAP_CODEC);
  }

  /** Gets the fluid shown at the position, blank if none is */
  private static FluidVariant getFluid(BlockAndTintGetter level, BlockPos pos) {
    if (level.getBlockEntityRenderData(pos) instanceof ModelData data) {
      FluidStack fluid = data.get(ModelProperties.FLUID_STACK);
      if (fluid != null && !fluid.isEmpty()) {
        return fluid.toVariant();
      }
    }
    return FluidVariant.blank();
  }

  /** Makes the quads for a fluid */
  private BuiltFluid build(FluidVariant variant) {
    FluidStack stack = new FluidStack(variant.getFluid(), FluidType.BUCKET_VOLUME, variant.getComponentsPatch());
    IClientFluidTypeExtensions attributes = IClientFluidTypeExtensions.of(stack.getFluid());
    return new BuiltFluid(fluid.get(ItemModelBase.getSprite(new Material(attributes.getStillTexture(stack))), -1, stack.getFluidType().getLightLevel(stack)), attributes.getTintColor(stack));
  }

  @Override
  public void collectParts(RandomSource random, List<BlockStateModelPart> output) {
    output.add(normal);
  }

  @Override
  public void emitQuads(QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, Predicate<Direction> cullTest) {
    RetexturedQuads.emit(emitter, body.get(RetexturedModel.getTexture(level, pos)), cullTest, useAmbientOcclusion, -1);
    FluidVariant variant = getFluid(level, pos);
    if (variant.isBlank()) {
      RetexturedQuads.emit(emitter, fluid.normal(), cullTest, useAmbientOcclusion, -1);
    } else {
      BuiltFluid built = fluids.computeIfAbsent(variant, this::build);
      RetexturedQuads.emit(emitter, built.quads, cullTest, useAmbientOcclusion, built.color);
    }
  }

  private record GeometryKey(FluidTextureModel model, FluidVariant fluid, @Nullable Block texture) {}

  @Override
  public Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
    return new GeometryKey(this, getFluid(level, pos), RetexturedModel.getTexture(level, pos));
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
   * @param fluids      Names of the textures that show the fluid
   * @param retextured  Names of the textures that follow the chosen block
   * @param uvLocked    Indexes of the elements whose texture stays put as the block is turned
   */
  public record Unbaked(Variant variant, List<String> fluids, List<String> retextured, List<Integer> uvLocked) implements CustomUnbakedBlockStateModel {
    public static final MapCodec<Unbaked> MAP_CODEC = RecordCodecBuilder.mapCodec(inst -> inst.group(
      Variant.MAP_CODEC.forGetter(Unbaked::variant),
      Codec.STRING.listOf().fieldOf("fluids").forGetter(Unbaked::fluids),
      Codec.STRING.listOf().optionalFieldOf("retextured", List.of()).forGetter(Unbaked::retextured),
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
      ModelState state = variant.modelState().asModelState();
      Set<Integer> uvLocked = Set.copyOf(this.uvLocked);
      RetexturedQuads fluid = RetexturedQuads.bake(baker, model, textures, state, uvLocked, fluids);
      RetexturedQuads body = RetexturedQuads.bake(baker, model, textures, state, uvLocked, retextured);
      return new FluidTextureModel(fluid.onlyRetextured(), body.without(fluid), fluid.normal(), model.getTopAmbientOcclusion(), model.resolveParticleMaterial(textures, baker));
    }
  }
}
