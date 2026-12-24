package slimeknights.mantle.client.model.util;

import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import com.mojang.math.Transformation;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.client.color.item.ItemTintSource;
import net.minecraft.client.color.item.ItemTintSources;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ResolvedModel;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.resources.Identifier;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4fc;
import slimeknights.mantle.Mantle;
import slimeknights.mantle.data.loadable.common.ColorLoadable;
import slimeknights.mantle.util.JsonHelper;
import slimeknights.mantle.util.LogicHelper;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Optional;

/**
 * Item model type for a flat item made of texture layers, as the vanilla generated model, where each layer may have a
 * fixed color and give off light. The layers are textures {@code layer0}, {@code layer1} and so on of the model JSON.
 *
 * <p>A layer with no fixed color takes the tint source at its index, if the definition has one, unless it sets
 * {@code no_tint}.
 */
public class MantleItemLayerModel implements ItemModel {
  /** Item model type ID */
  public static final Identifier ID = Mantle.getResource("item_layer");

  private final ItemModelBase base;
  private final ItemLayerBuilder.Built quads;
  /** Tint source for each tint index, null where the color is fixed */
  private final ItemTintSource[] tintSources;

  private MantleItemLayerModel(ItemModelBase base, ItemLayerBuilder.Built quads, ItemTintSource[] tintSources) {
    this.base = base;
    this.quads = quads;
    this.tintSources = tintSources;
  }

  @Override
  public void update(ItemStackRenderState output, ItemStack stack, ItemModelResolver resolver, ItemDisplayContext displayContext, @Nullable ClientLevel level, @Nullable ItemOwner owner, int seed) {
    output.appendModelIdentityElement(this);
    ItemStackRenderState.LayerRenderState layer = output.newLayer();
    ItemModelBase.applyFoil(output, layer, stack);
    int[] tints = quads.tints();
    if (tints.length > 0) {
      IntList tintLayers = layer.tintLayers();
      for (int i = 0; i < tints.length; i++) {
        int tint = tints[i];
        if (tintSources[i] != null) {
          tint = tintSources[i].calculate(stack, level, owner == null ? null : owner.asLivingEntity());
          output.appendModelIdentityElement(tint);
        }
        tintLayers.add(tint);
      }
    }
    layer.setExtents(quads::extents);
    base.applyTo(layer, displayContext);
    layer.setQuads(displayContext == ItemDisplayContext.GUI ? quads.front() : quads.all());
    if (quads.animated()) {
      output.setAnimated();
    }
  }

  /**
   * Settings of one layer
   * @param color       Fixed color in ARGB format, -1 for none
   * @param luminosity  Light the layer gives off, 0 to 15
   * @param noTint      If true, the layer ignores the tint source at its index
   */
  public record LayerData(int color, int luminosity, boolean noTint) {
    public static final LayerData DEFAULT = new LayerData(-1, 0, false);

    /** Parses the layer data from JSON */
    public static LayerData fromJson(JsonObject json) {
      int color = ColorLoadable.ALPHA.getOrWhite(json, "color");
      // TODO: rename this field to emissivity at some point
      int luminosity = GsonHelper.getAsInt(json, "luminosity", 0);
      boolean noTint = GsonHelper.getAsBoolean(json, "no_tint", false);
      return new LayerData(color, luminosity, noTint);
    }
  }

  /** Item model before baking */
  public record Unbaked(Identifier model, Optional<Transformation> transformation, List<LayerData> layers, List<ItemTintSource> tints) implements ItemModel.Unbaked {
    public static final MapCodec<Unbaked> MAP_CODEC = JsonMapCodec.of(Unbaked::fromJson);

    /** Reads the model from JSON */
    public static Unbaked fromJson(JsonObject json) {
      Identifier model = JsonHelper.getResourceLocation(json, "model");
      Optional<Transformation> transformation = Optional.empty();
      if (json.has("transformation")) {
        transformation = Optional.of(Transformation.EXTENDED_CODEC.parse(JsonOps.INSTANCE, json.get("transformation")).getOrThrow(JsonSyntaxException::new));
      }
      List<LayerData> layers = List.of();
      if (json.has("layers")) {
        layers = JsonHelper.parseList(json, "layers", LayerData::fromJson);
      }
      List<ItemTintSource> tints = List.of();
      if (json.has("tints")) {
        tints = ItemTintSources.CODEC.listOf().parse(JsonOps.INSTANCE, json.get("tints")).getOrThrow(JsonSyntaxException::new);
      }
      return new Unbaked(model, transformation, layers, tints);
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
      ItemModelBase base = ItemModelBase.resolve(context, model, parent, transformation, "layer0");
      ModelBaker baker = context.blockModelBaker();
      ResolvedModel resolved = baker.getModel(model);
      ItemLayerBuilder builder = new ItemLayerBuilder();
      // find the layers, then add them top down
      int count = 0;
      while (base.hasTexture("layer" + count)) {
        count++;
      }
      ItemTintSource[] tintSources = new ItemTintSource[count];
      int[] tintIndexes = new int[count];
      for (int i = count - 1; i >= 0; i--) {
        Material material = base.getTexture("layer" + i);
        LayerData data = LogicHelper.getOrDefault(layers, i, LayerData.DEFAULT);
        // a layer wanting a tint source gets a tint index of its own, filled in each time the item is drawn
        int tintIndex = -1;
        ItemTintSource source = null;
        if (data.color() != -1) {
          tintIndex = builder.addTint(data.color());
        } else if (!data.noTint() && i < tints.size()) {
          // marker color no layer will ask for, so the index is not shared with a fixed color
          tintIndex = builder.addTint(0x00FFFFFF - i);
          source = tints.get(i);
        }
        tintIndexes[i] = tintIndex;
        tintSources[i] = source;
        builder.addTintedSprite(baker.materials().get(material, resolved).sprite(), tintIndex, data.luminosity(), null);
      }
      ItemLayerBuilder.Built built = builder.build();
      // order the tint sources by tint index
      ItemTintSource[] sourceByIndex = new ItemTintSource[built.tints().length];
      for (int i = 0; i < count; i++) {
        if (tintSources[i] != null) {
          sourceByIndex[tintIndexes[i]] = tintSources[i];
        }
      }
      return new MantleItemLayerModel(base, built, sourceByIndex);
    }
  }
}
