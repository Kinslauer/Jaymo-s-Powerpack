package com.jaymostinkering.neo.data.tags;

import com.jaymostinkering.neo.common.data.ExistingFileHelper;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * Tag provider for registries whose entries exist in code (items, blocks, fluids ...), so tags can be given the
 * entries themselves. Minecraft had this class until its tag providers moved to keys only.
 */
public abstract class IntrinsicHolderTagsProvider<T> extends TagsProvider<T> {
  protected final Function<T, ResourceKey<T>> keyExtractor;

  protected IntrinsicHolderTagsProvider(PackOutput output, ResourceKey<? extends Registry<T>> registryKey, CompletableFuture<HolderLookup.Provider> lookupProvider, Function<T, ResourceKey<T>> keyExtractor, String modId, @Nullable ExistingFileHelper existingFileHelper) {
    super(output, registryKey, lookupProvider, modId, existingFileHelper);
    this.keyExtractor = keyExtractor;
  }

  protected IntrinsicHolderTagsProvider(PackOutput output, ResourceKey<? extends Registry<T>> registryKey, CompletableFuture<HolderLookup.Provider> lookupProvider, CompletableFuture<TagLookup<T>> parentProvider, Function<T, ResourceKey<T>> keyExtractor, String modId, @Nullable ExistingFileHelper existingFileHelper) {
    super(output, registryKey, lookupProvider, parentProvider, modId, existingFileHelper);
    this.keyExtractor = keyExtractor;
  }

  @Override
  protected IntrinsicTagAppender<T> tag(TagKey<T> tag) {
    return new IntrinsicTagAppender<>(net.minecraft.data.tags.TagAppender.forBuilder(getOrCreateRawBuilder(tag)), keyExtractor, modId);
  }

  /** Appender taking the entries themselves as well as keys */
  public static class IntrinsicTagAppender<T> extends TagAppender<T> {
    private final Function<T, ResourceKey<T>> keyExtractor;

    public IntrinsicTagAppender(net.minecraft.data.tags.TagAppender<T> delegate, Function<T, ResourceKey<T>> keyExtractor, String modId) {
      super(delegate);
      this.keyExtractor = keyExtractor;
    }

    /** Adds an entry */
    public IntrinsicTagAppender<T> add(T value) {
      add(keyExtractor.apply(value));
      return this;
    }

    /** Adds several entries */
    @SafeVarargs
    public final IntrinsicTagAppender<T> add(T... values) {
      for (T value : values) {
        add(keyExtractor.apply(value));
      }
      return this;
    }

    @Override
    public IntrinsicTagAppender<T> add(ResourceKey<T> element) {
      super.add(element);
      return this;
    }

    @Override
    public IntrinsicTagAppender<T> addOptional(ResourceKey<T> element) {
      super.addOptional(element);
      return this;
    }

    @Override
    public IntrinsicTagAppender<T> addOptional(Identifier element) {
      super.addOptional(element);
      return this;
    }

    @Override
    public IntrinsicTagAppender<T> addTag(TagKey<T> tag) {
      super.addTag(tag);
      return this;
    }

    /** Takes entries back out of this tag */
    @SafeVarargs
    public final IntrinsicTagAppender<T> remove(T first, T... rest) {
      remove(keyExtractor.apply(first));
      for (T value : rest) {
        remove(keyExtractor.apply(value));
      }
      return this;
    }

    @Override
    public IntrinsicTagAppender<T> remove(TagKey<T> tag) {
      super.remove(tag);
      return this;
    }

    @SafeVarargs
    @Override
    public final IntrinsicTagAppender<T> addTags(TagKey<T>... tags) {
      super.addTags(tags);
      return this;
    }

    @SafeVarargs
    @Override
    public final IntrinsicTagAppender<T> addOptionalTags(TagKey<T>... tags) {
      super.addOptionalTags(tags);
      return this;
    }

    @Override
    public IntrinsicTagAppender<T> addOptionalTag(TagKey<T> tag) {
      super.addOptionalTag(tag);
      return this;
    }

    @Override
    public IntrinsicTagAppender<T> addOptionalTag(Identifier tag) {
      super.addOptionalTag(tag);
      return this;
    }

    @Override
    public IntrinsicTagAppender<T> replace() {
      super.replace();
      return this;
    }

    @Override
    public IntrinsicTagAppender<T> replace(boolean replace) {
      super.replace(replace);
      return this;
    }
  }
}
