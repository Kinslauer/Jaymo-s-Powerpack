package slimeknights.tconstruct.library.client.model.tools;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemModels;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4fc;
import slimeknights.mantle.client.model.util.JsonMapCodec;
import slimeknights.mantle.data.loadable.Loadables;
import slimeknights.mantle.util.JsonHelper;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.library.client.model.TinkerItemProperties;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;

/**
 * Item model type that swaps the model by the properties in {@link TinkerItemProperties}, such as a bow being drawn or
 * a tool being broken. Each override lists the least value of each property it needs, and the last override in the list
 * whose properties are all reached is the one shown. With no match the fallback is shown.
 */
public class ToolOverridesModel implements ItemModel {
  /** Item model type ID */
  public static final Identifier ID = TConstruct.getResource("overrides");

  /** Properties used by any override, in the order their values are stored */
  private final TinkerItemProperties.Property[] properties;
  private final BakedOverride[] overrides;
  private final ItemModel fallback;

  private ToolOverridesModel(TinkerItemProperties.Property[] properties, BakedOverride[] overrides, ItemModel fallback) {
    this.properties = properties;
    this.overrides = overrides;
    this.fallback = fallback;
  }

  /**
   * Override after baking
   * @param indexes  Index of each needed property in the property array
   * @param values   Least value of each needed property
   * @param model    Model to show
   */
  private record BakedOverride(int[] indexes, float[] values, ItemModel model) {
    /** Checks if the given property values reach this override */
    boolean matches(float[] current) {
      for (int i = 0; i < indexes.length; i++) {
        if (current[indexes[i]] < values[i]) {
          return false;
        }
      }
      return true;
    }
  }

  @Override
  public void update(ItemStackRenderState output, ItemStack stack, ItemModelResolver resolver, ItemDisplayContext displayContext, @Nullable ClientLevel level, @Nullable ItemOwner owner, int seed) {
    LivingEntity holder = owner == null ? null : owner.asLivingEntity();
    float[] current = new float[properties.length];
    for (int i = 0; i < properties.length; i++) {
      current[i] = properties[i].get(stack, level, holder, seed);
    }
    ItemModel model = fallback;
    for (int i = overrides.length - 1; i >= 0; i--) {
      if (overrides[i].matches(current)) {
        model = overrides[i].model;
        break;
      }
    }
    model.update(output, stack, resolver, displayContext, level, owner, seed);
  }

  /**
   * Override before baking
   * @param predicate  Least value of each property needed to show the model
   * @param model      Model to show
   */
  public record UnbakedOverride(Map<Identifier, Float> predicate, ItemModel.Unbaked model) {
    /** Reads an override from JSON */
    public static UnbakedOverride fromJson(JsonObject json) {
      Map<Identifier, Float> predicate = new LinkedHashMap<>();
      for (Entry<String, JsonElement> entry : GsonHelper.getAsJsonObject(json, "predicate").entrySet()) {
        Identifier id = Loadables.RESOURCE_LOCATION.parseString(entry.getKey(), "predicate");
        if (TinkerItemProperties.get(id) == null) {
          throw new JsonSyntaxException("Unknown tool property " + id);
        }
        predicate.put(id, GsonHelper.convertToFloat(entry.getValue(), entry.getKey()));
      }
      return new UnbakedOverride(predicate, readModel(json, "model"));
    }
  }

  /** Reads a nested item model from JSON */
  private static ItemModel.Unbaked readModel(JsonObject json, String key) {
    return ItemModels.CODEC.parse(JsonOps.INSTANCE, GsonHelper.getAsJsonObject(json, key)).getOrThrow(JsonSyntaxException::new);
  }

  /** Item model before baking */
  public record Unbaked(List<UnbakedOverride> overrides, ItemModel.Unbaked fallback) implements ItemModel.Unbaked {
    public static final MapCodec<Unbaked> MAP_CODEC = JsonMapCodec.of(Unbaked::fromJson);

    /** Reads the model from JSON */
    public static Unbaked fromJson(JsonObject json) {
      return new Unbaked(JsonHelper.parseList(json, "overrides", UnbakedOverride::fromJson), readModel(json, "fallback"));
    }

    @Override
    public MapCodec<Unbaked> type() {
      return MAP_CODEC;
    }

    @Override
    public void resolveDependencies(Resolver resolver) {
      fallback.resolveDependencies(resolver);
      for (UnbakedOverride override : overrides) {
        override.model.resolveDependencies(resolver);
      }
    }

    @Override
    public ItemModel bake(BakingContext context, Matrix4fc parent) {
      List<Identifier> ids = new ArrayList<>();
      BakedOverride[] baked = new BakedOverride[overrides.size()];
      for (int i = 0; i < baked.length; i++) {
        UnbakedOverride override = overrides.get(i);
        int[] indexes = new int[override.predicate.size()];
        float[] values = new float[indexes.length];
        int j = 0;
        for (Entry<Identifier, Float> entry : override.predicate.entrySet()) {
          int index = ids.indexOf(entry.getKey());
          if (index == -1) {
            index = ids.size();
            ids.add(entry.getKey());
          }
          indexes[j] = index;
          values[j] = entry.getValue();
          j++;
        }
        baked[i] = new BakedOverride(indexes, values, override.model.bake(context, parent));
      }
      TinkerItemProperties.Property[] properties = new TinkerItemProperties.Property[ids.size()];
      for (int i = 0; i < properties.length; i++) {
        properties[i] = TinkerItemProperties.get(ids.get(i));
      }
      return new ToolOverridesModel(properties, baked, fallback.bake(context, parent));
    }
  }
}
