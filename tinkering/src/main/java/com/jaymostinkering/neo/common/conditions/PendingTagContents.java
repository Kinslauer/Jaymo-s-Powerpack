package com.jaymostinkering.neo.common.conditions;

import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The tags a server data reload has loaded but not yet bound. Minecraft binds the tags of its built-in registries
 * (items, blocks, fluids) only once every data listener has finished, so a tag condition read during the reload would
 * see the last reload's contents, or none on the first; this keeps the loaded lists so conditions see the new ones.
 */
public final class PendingTagContents {
  private static volatile Map<ResourceKey<?>, Map<? extends TagKey<?>, ? extends List<? extends Holder<?>>>> loaded = Map.of();
  private static Map<ResourceKey<?>, Map<? extends TagKey<?>, ? extends List<? extends Holder<?>>>> building = new ConcurrentHashMap<>();

  private PendingTagContents() {}

  /** A reload starts loading tags */
  public static void begin() {
    building = new ConcurrentHashMap<>();
    loaded = building;
  }

  /** A registry's tags were loaded */
  public static <T> void loaded(ResourceKey<? extends Registry<T>> registry, Map<TagKey<T>, List<Holder<T>>> tags) {
    building.put(registry, tags);
  }

  /** The loaded tags of the registry, or null if this reload didn't load that registry's tags */
  @SuppressWarnings("unchecked")
  public static <T> @Nullable Map<TagKey<T>, List<Holder<T>>> get(ResourceKey<? extends Registry<T>> registry) {
    return (Map<TagKey<T>, List<Holder<T>>>) loaded.get(registry);
  }
}
