package com.jaymostinkering.neo.client.model.data;

import org.jspecify.annotations.Nullable;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Values a block entity hands its block model, as NeoForge's ModelData. On Fabric a block entity passes this from
 * {@code getRenderData()} and models read it back from the level's block getter.
 */
public final class ModelData {
  public static final ModelData EMPTY = new ModelData(Map.of());

  private final Map<ModelProperty<?>, Object> properties;

  private ModelData(Map<ModelProperty<?>, Object> properties) {
    this.properties = properties;
  }

  public Set<ModelProperty<?>> getProperties() {
    return properties.keySet();
  }

  public boolean has(ModelProperty<?> property) {
    return properties.containsKey(property);
  }

  @SuppressWarnings("unchecked")
  public <T> @Nullable T get(ModelProperty<T> property) {
    return (T) properties.get(property);
  }

  /** Builder starting with this data's values */
  public Builder derive() {
    return new Builder(this);
  }

  public static Builder builder() {
    return new Builder(null);
  }

  public static final class Builder {
    private final Map<ModelProperty<?>, Object> properties = new IdentityHashMap<>();

    private Builder(@Nullable ModelData parent) {
      if (parent != null) {
        properties.putAll(parent.properties);
      }
    }

    public <T> Builder with(ModelProperty<T> property, T value) {
      if (!property.test(value)) {
        throw new IllegalArgumentException("Value " + value + " is not valid for the model property");
      }
      properties.put(property, value);
      return this;
    }

    public ModelData build() {
      return properties.isEmpty() ? EMPTY : new ModelData(Map.copyOf(properties));
    }
  }
}
