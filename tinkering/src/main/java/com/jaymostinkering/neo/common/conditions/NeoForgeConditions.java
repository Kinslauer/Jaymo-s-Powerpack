package com.jaymostinkering.neo.common.conditions;

import com.jaymostinkering.neo.event.AddReloadListenerEvent;
import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceCondition;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceConditionType;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Carries NeoForge style load conditions inside Fabric's {@code fabric:load_conditions}, so recipes, advancements and
 * loot tables that Minecraft loads itself can be guarded by the conditions Mantle and Tinkers' Construct define (a tag
 * having entries, a config option being on). Mantle's own data loaders read {@link ICondition#CONDITIONS_KEY} directly.
 */
public record NeoForgeConditions(List<ICondition> conditions) implements ResourceCondition {
  public static final MapCodec<NeoForgeConditions> CODEC = ICondition.LIST_CODEC.xmap(NeoForgeConditions::new, NeoForgeConditions::conditions).fieldOf("conditions");
  public static final ResourceConditionType<NeoForgeConditions> TYPE = ResourceConditionType.create(Identifier.fromNamespaceAndPath("jaymostinkering", "conditions"), CODEC);

  @Override
  public ResourceConditionType<?> getType() {
    return TYPE;
  }

  @Override
  public boolean test(RegistryOps.@Nullable RegistryInfoLookup registryInfo) {
    return ICondition.conditionsMatched(conditions, new LoadingContext(registryInfo, AddReloadListenerEvent.currentConditionContext));
  }

  /**
   * Tags as they stand while Minecraft loads its own data. Recipes, advancements and loot tables load before any
   * reload listener is given the reload's registries, so the tags come from what the tag loader just read
   * ({@link PendingTagContents}), then from the registries the file is being read with, and last from the reload
   * listeners' context.
   */
  private record LoadingContext(RegistryOps.@Nullable RegistryInfoLookup registryInfo, ICondition.IContext fallback) implements ICondition.IContext {
    @Override
    public <T> Collection<Holder<T>> getTag(TagKey<T> key) {
      Map<TagKey<T>, List<Holder<T>>> pending = PendingTagContents.get(key.registry());
      if (pending != null) {
        return pending.getOrDefault(key, List.of());
      }
      if (registryInfo != null) {
        Optional<HolderGetter<T>> getter = registryInfo.lookup(key.registry());
        if (getter.isPresent()) {
          Optional<HolderSet.Named<T>> set = getter.get().get(key);
          // a tag the registry has made a place for but not filled yet has no entries to ask for
          return set.isPresent() && set.get().isBound() ? set.get().stream().toList() : List.of();
        }
      }
      return fallback.getTag(key);
    }

    @Override
    public <T> Map<Identifier, Collection<Holder<T>>> getAllTags(ResourceKey<? extends Registry<T>> key) {
      Map<TagKey<T>, List<Holder<T>>> pending = PendingTagContents.get(key);
      if (pending != null) {
        return pending.entrySet().stream().collect(Collectors.toMap(entry -> entry.getKey().location(), entry -> List.copyOf(entry.getValue())));
      }
      return fallback.getAllTags(key);
    }
  }
}
