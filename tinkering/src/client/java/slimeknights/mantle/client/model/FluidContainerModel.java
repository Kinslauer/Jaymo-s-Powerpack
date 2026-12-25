package slimeknights.mantle.client.model;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import com.jaymostinkering.neo.client.extensions.common.IClientFluidTypeExtensions;
import com.jaymostinkering.neo.fluids.FluidStack;
import com.jaymostinkering.neo.fluids.FluidType;
import com.jaymostinkering.neo.fluids.FluidUtil;
import com.mojang.math.Transformation;
import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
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
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import slimeknights.mantle.Mantle;
import slimeknights.mantle.client.model.util.ItemLayerBuilder;
import slimeknights.mantle.client.model.util.ItemModelBase;
import slimeknights.mantle.client.model.util.JsonMapCodec;
import slimeknights.mantle.data.loadable.Loadables;
import slimeknights.mantle.util.JsonHelper;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Item model for a bucket, can or other fluid container: the {@code base} texture with the fluid showing through the
 * shape of the {@code fluid} mask texture, in the fluid's own texture, color and glow.
 *
 * <p>The fluid is either fixed in the item definition ({@code "fluid": "mod:name"}, or an object with {@code name} and
 * {@code optional} for fluids that may not exist) or, when none is given, read from the stack. A fluid lighter than air
 * turns the item upside down unless {@code flip_gas} is false.
 */
public class FluidContainerModel implements ItemModel {
  public static final Identifier ID = Mantle.getResource("fluid_container");
  /** Turns the item upside down about its middle, for gasses */
  private static final Transformation FLIP = new Transformation(new Vector3f(1, 1, 0), new Quaternionf(0, 0, 1, 0), null, null);

  private final ItemModelBase base;
  private final FluidStack fluid;
  private final boolean flipGas;
  /** Quads for each fluid seen */
  private final Map<FluidVariant, ItemLayerBuilder.Built> cache = new ConcurrentHashMap<>();

  private FluidContainerModel(ItemModelBase base, FluidStack fluid, boolean flipGas) {
    this.base = base;
    this.fluid = fluid;
    this.flipGas = flipGas;
  }

  @Override
  public void update(ItemStackRenderState output, ItemStack stack, ItemModelResolver resolver, ItemDisplayContext displayContext, @Nullable ClientLevel level, @Nullable ItemOwner owner, int seed) {
    FluidStack contained = fluid;
    if (contained.isEmpty()) {
      contained = FluidUtil.getFluidContained(stack).orElse(FluidStack.EMPTY);
    }
    FluidVariant key = contained.toVariant();
    output.appendModelIdentityElement(this);
    output.appendModelIdentityElement(key);
    ItemLayerBuilder.Built built = cache.get(key);
    if (built == null) {
      built = build(contained);
      cache.put(key, built);
    }
    base.addLayer(output, stack, displayContext, built);
  }

  /** Makes the quads for the given fluid */
  private ItemLayerBuilder.Built build(FluidStack fluid) {
    ItemLayerBuilder builder = new ItemLayerBuilder();
    Transformation transform = null;
    // the fluid goes on top of the container
    if (!fluid.isEmpty() && base.hasTexture("fluid")) {
      if (flipGas && fluid.getFluidType().isLighterThanAir()) {
        transform = FLIP;
      }
      IClientFluidTypeExtensions clientFluid = IClientFluidTypeExtensions.of(fluid.getFluid());
      TextureAtlasSprite mask = ItemModelBase.getSprite(base.getTexture("fluid"));
      TextureAtlasSprite still = ItemModelBase.getSprite(new Material(clientFluid.getStillTexture(fluid)));
      builder.addMasked(mask, still, clientFluid.getTintColor(fluid), fluid.getFluidType().getLightLevel(fluid), transform);
    }
    if (base.hasTexture("base")) {
      builder.addSprite(ItemModelBase.getSprite(base.getTexture("base")), -1, 0, transform);
    }
    return builder.build();
  }

  /**
   * Item model before baking
   * @param model           Model JSON giving the {@code base} and {@code fluid} textures and how the item is held
   * @param transformation  Transformation of the whole item
   * @param fluid           Fixed fluid, if empty uses the fluid in the stack
   * @param flipGas         If true, a fluid lighter than air turns the item upside down
   */
  public record Unbaked(Identifier model, Optional<Transformation> transformation, FluidStack fluid, boolean flipGas) implements ItemModel.Unbaked {
    public static final MapCodec<Unbaked> MAP_CODEC = JsonMapCodec.of(Unbaked::fromJson);

    /** Reads the model from JSON */
    public static Unbaked fromJson(JsonObject json) {
      Identifier model = JsonHelper.getResourceLocation(json, "model");
      FluidStack fluidStack = FluidStack.EMPTY;
      if (json.has("fluid")) {
        JsonElement fluidElement = json.get("fluid");
        Fluid fluid;
        if (fluidElement.isJsonObject()) {
          JsonObject fluidObject = fluidElement.getAsJsonObject();
          if (GsonHelper.getAsBoolean(fluidObject, "optional", false)) {
            try {
              fluid = Loadables.FLUID.getIfPresent(fluidObject, "name");
            } catch (JsonSyntaxException e) {
              Mantle.logger.debug("Caught error parsing optional fluid in mantle:fluid_container model, replacing with lava: {}", e.getMessage());
              fluid = Fluids.LAVA;
            }
          } else {
            fluid = Loadables.FLUID.getIfPresent(fluidObject, "name");
          }
        } else {
          fluid = Loadables.FLUID.convert(fluidElement, "fluid");
        }
        fluidStack = new FluidStack(fluid, FluidType.BUCKET_VOLUME);
      }
      boolean flipGas = GsonHelper.getAsBoolean(json, "flip_gas", true);
      Optional<Transformation> transformation = Optional.empty();
      if (json.has("transformation")) {
        transformation = Optional.of(Transformation.EXTENDED_CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, json.get("transformation")).getOrThrow(JsonSyntaxException::new));
      }
      return new Unbaked(model, transformation, fluidStack, flipGas);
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
      return new FluidContainerModel(ItemModelBase.resolve(context, model, parent, transformation, "base"), fluid, flipGas);
    }
  }
}
