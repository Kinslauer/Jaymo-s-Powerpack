package com.jaymostinkering.neo.common.conditions;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;

import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Condition context reading tags from the registry lookup of a data reload. Tags are loaded before the other data
 * reload listeners run, so the lookup already holds the tags of the reload in progress.
 */
public record LookupConditionContext(HolderLookup.Provider lookup) implements ICondition.IContext {
  @Override
  public <T> Collection<Holder<T>> getTag(TagKey<T> key) {
    return lookup.lookup(key.registry())
      .flatMap(registry -> registry.get(key))
      .<Collection<Holder<T>>>map(set -> set.stream().toList())
      .orElse(Set.of());
  }

  @Override
  public <T> Map<Identifier, Collection<Holder<T>>> getAllTags(ResourceKey<? extends Registry<T>> key) {
    return lookup.lookup(key)
      .<Map<Identifier, Collection<Holder<T>>>>map(registry -> registry.listTags().collect(Collectors.toMap(
        (HolderSet.Named<T> set) -> set.key().location(), set -> set.stream().toList())))
      .orElse(Map.of());
  }
}
