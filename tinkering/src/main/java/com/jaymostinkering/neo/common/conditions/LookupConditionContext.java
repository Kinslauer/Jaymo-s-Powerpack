package com.jaymostinkering.neo.common.conditions;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Condition context reading the tags of a data reload in progress. Tags of the registries the reload loaded come from
 * {@link PendingTagContents} (Minecraft binds them only after every listener has run); the rest, such as the world gen
 * registries loaded with their tags, from the reload's registry lookup.
 */
public record LookupConditionContext(HolderLookup.Provider lookup) implements ICondition.IContext {
  @Override
  public <T> Collection<Holder<T>> getTag(TagKey<T> key) {
    Map<TagKey<T>, List<Holder<T>>> pending = PendingTagContents.get(key.registry());
    if (pending != null) {
      return pending.getOrDefault(key, List.of());
    }
    return lookup.lookup(key.registry())
      .flatMap(registry -> registry.get(key))
      .<Collection<Holder<T>>>map(set -> set.stream().toList())
      .orElse(Set.of());
  }

  @Override
  public <T> Map<Identifier, Collection<Holder<T>>> getAllTags(ResourceKey<? extends Registry<T>> key) {
    Map<TagKey<T>, List<Holder<T>>> pending = PendingTagContents.get(key);
    if (pending != null) {
      return pending.entrySet().stream().collect(Collectors.toMap(entry -> entry.getKey().location(), entry -> List.copyOf(entry.getValue())));
    }
    return lookup.lookup(key)
      .<Map<Identifier, Collection<Holder<T>>>>map(registry -> registry.listTags().collect(Collectors.toMap(
        (HolderSet.Named<T> set) -> set.key().location(), set -> set.stream().toList())))
      .orElse(Map.of());
  }
}
