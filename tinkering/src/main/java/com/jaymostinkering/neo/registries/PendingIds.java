package com.jaymostinkering.neo.registries;

import net.minecraft.resources.ResourceKey;
import org.jspecify.annotations.Nullable;

/**
 * Since 1.21.2 every item and block must be told its registry name in its properties before it's made ("Item id not
 * set"). Mantle and Tinkers' Construct make them in suppliers that don't know it, so a deferred register notes the key
 * here while it runs a supplier, and the property mixins ({@code ItemPropertiesMixin}, {@code BlockPropertiesMixin})
 * fill it in when the properties have none.
 */
public final class PendingIds {
  private static final ThreadLocal<ResourceKey<?>> CURRENT = new ThreadLocal<>();

  private PendingIds() {}

  /** Runs a supplier with the key it's making */
  public static <T> T with(ResourceKey<?> key, java.util.function.Supplier<T> supplier) {
    ResourceKey<?> old = CURRENT.get();
    CURRENT.set(key);
    try {
      return supplier.get();
    } finally {
      if (old == null) {
        CURRENT.remove();
      } else {
        CURRENT.set(old);
      }
    }
  }

  /** The key being made in the given registry, if any */
  @SuppressWarnings("unchecked")
  public static <T> @Nullable ResourceKey<T> current(ResourceKey<? extends net.minecraft.core.Registry<T>> registry) {
    ResourceKey<?> key = CURRENT.get();
    return key != null && key.isFor(registry) ? (ResourceKey<T>) key : null;
  }
}
