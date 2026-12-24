package slimeknights.tconstruct.library.client.data.material;

import com.google.common.collect.ImmutableMap;
import com.google.common.collect.ImmutableSet;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.resources.Identifier;
import slimeknights.tconstruct.library.materials.MaterialVariantId;
import slimeknights.tconstruct.library.materials.stats.MaterialStatsId;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;

/** Class representing an override allowing a stat type to include a material withot modifying its render info */
public record StatOverride(Map<MaterialStatsId,Set<Identifier>> overrides) {
  public static final StatOverride EMPTY = new StatOverride(Collections.emptyMap());

  /** Checks if the material has the given override */
  public boolean hasOverride(MaterialStatsId statsId, Identifier location) {
    return overrides.getOrDefault(statsId, Collections.emptySet()).contains(location);
  }

  /** Serializes this to JSON */
  public JsonObject serialize() {
    JsonObject json = new JsonObject();
    for (Entry<MaterialStatsId, Set<Identifier>> entry : overrides.entrySet()) {
      JsonArray array = new JsonArray();
      for (Identifier value : entry.getValue()) {
        array.add(value.toString());
      }
      json.add(entry.getKey().toString(), array);
    }
    return json;
  }

  @SuppressWarnings("UnusedReturnValue")
  public static class Builder {
    private final Map<MaterialStatsId,ImmutableSet.Builder<Identifier>> builder = new LinkedHashMap<>();

    /** Adds a texture to the builder */
    public Builder add(MaterialStatsId statsId, Identifier texture) {
      builder.computeIfAbsent(statsId, id -> ImmutableSet.builder()).add(texture);
      return this;
    }

    /** Adds a texture to the builder */
    public Builder addVariant(MaterialStatsId statsId, MaterialVariantId texture) {
      return add(statsId, texture.getLocation('_'));
    }

    /** Builds the final instance */
    public StatOverride build() {
      if (builder.isEmpty()) {
        return EMPTY;
      }

      ImmutableMap.Builder<MaterialStatsId,Set<Identifier>> builder = ImmutableMap.builder();
      for (Entry<MaterialStatsId,ImmutableSet.Builder<Identifier>> entry : this.builder.entrySet()) {
        builder.put(entry.getKey(), entry.getValue().build());
      }
      return new StatOverride(builder.build());
    }
  }
}
