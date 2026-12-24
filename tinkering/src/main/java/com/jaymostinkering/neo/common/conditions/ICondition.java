package com.jaymostinkering.neo.common.conditions;

import com.jaymostinkering.neo.registries.NeoForgeRegistries;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A condition on loading a piece of data, as NeoForge's ICondition: written as {@code {"type": "...", ...}} with its
 * type from {@link NeoForgeRegistries#CONDITION_SERIALIZERS}. Data files list them under {@link #CONDITIONS_KEY}.
 */
public interface ICondition {
  /** The key data files list their conditions under */
  String CONDITIONS_KEY = "neoforge:conditions";

  Codec<ICondition> CODEC = Codec.lazyInitialized(() -> NeoForgeRegistries.CONDITION_SERIALIZERS.byNameCodec()
    .dispatch("type", ICondition::codec, codec -> codec));
  Codec<List<ICondition>> LIST_CODEC = CODEC.listOf();

  /** Whether the data this guards should load */
  boolean test(IContext context);

  /** The codec of this condition */
  MapCodec<? extends ICondition> codec();

  /** Whether every condition passes */
  static boolean conditionsMatched(List<ICondition> conditions, IContext context) {
    for (ICondition condition : conditions) {
      if (!condition.test(context)) {
        return false;
      }
    }
    return true;
  }

  /** What a condition can look at: the tags as they are loading */
  interface IContext {
    IContext EMPTY = new IContext() {
      @Override
      public <T> Collection<Holder<T>> getTag(TagKey<T> key) {
        return Set.of();
      }

      @Override
      public <T> Map<Identifier, Collection<Holder<T>>> getAllTags(ResourceKey<? extends Registry<T>> registry) {
        return Map.of();
      }
    };
    /** For places tags can't be checked yet; asking throws */
    IContext TAGS_INVALID = new IContext() {
      @Override
      public <T> Collection<Holder<T>> getTag(TagKey<T> key) {
        throw new UnsupportedOperationException("Usage of tag-based conditions is not permitted in this context!");
      }

      @Override
      public <T> Map<Identifier, Collection<Holder<T>>> getAllTags(ResourceKey<? extends Registry<T>> registry) {
        throw new UnsupportedOperationException("Usage of tag-based conditions is not permitted in this context!");
      }
    };

    <T> Collection<Holder<T>> getTag(TagKey<T> key);

    <T> Map<Identifier, Collection<Holder<T>>> getAllTags(ResourceKey<? extends Registry<T>> registry);
  }
}
