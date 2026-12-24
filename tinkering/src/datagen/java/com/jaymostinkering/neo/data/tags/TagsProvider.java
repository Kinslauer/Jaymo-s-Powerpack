package com.jaymostinkering.neo.data.tags;

import com.jaymostinkering.neo.common.data.ExistingFileHelper;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.concurrent.CompletableFuture;

/**
 * Tag provider with the builder methods Mantle and Tinkers' Construct were written against (NeoForge's additions to
 * the tag appender: optional tags by name, several tags at once, replace). Tags added with {@code addTag} are not
 * checked against this provider's own tags, as NeoForge accepted any tag that exists in the game or another mod.
 */
public abstract class TagsProvider<T> extends net.minecraft.data.tags.TagsProvider<T> {
  protected final String modId;

  protected TagsProvider(PackOutput output, ResourceKey<? extends Registry<T>> registryKey, CompletableFuture<HolderLookup.Provider> lookupProvider, String modId, @Nullable ExistingFileHelper existingFileHelper) {
    super(output, registryKey, lookupProvider);
    this.modId = modId;
  }

  protected TagsProvider(PackOutput output, ResourceKey<? extends Registry<T>> registryKey, CompletableFuture<HolderLookup.Provider> lookupProvider, CompletableFuture<TagLookup<T>> parentProvider, String modId, @Nullable ExistingFileHelper existingFileHelper) {
    super(output, registryKey, lookupProvider, parentProvider);
    this.modId = modId;
  }

  @Override
  protected TagAppender<T> tag(TagKey<T> tag) {
    return new TagAppender<>(net.minecraft.data.tags.TagAppender.forBuilder(getOrCreateRawBuilder(tag)));
  }

  /** Appender taking entries by key */
  public static class TagAppender<T> implements net.minecraft.data.tags.TagAppender<T> {
    private final net.minecraft.data.tags.TagAppender<T> delegate;

    protected TagAppender(net.minecraft.data.tags.TagAppender<T> delegate) {
      this.delegate = delegate;
    }

    @Override
    public TagAppender<T> add(ResourceKey<T> element) {
      delegate.add(element);
      return this;
    }

    @SafeVarargs
    @Override
    public final TagAppender<T> add(ResourceKey<T>... elements) {
      for (ResourceKey<T> element : elements) {
        delegate.add(element);
      }
      return this;
    }

    @Override
    public TagAppender<T> addOptional(ResourceKey<T> element) {
      delegate.addOptional(element);
      return this;
    }

    /** Adds an entry by name that may be missing */
    public TagAppender<T> addOptional(Identifier element) {
      delegate.getBuilder().addOptionalElement(element);
      return this;
    }

    @Override
    public TagAppender<T> addTag(TagKey<T> tag) {
      delegate.forceAddTag(tag);
      return this;
    }

    /** Takes a tag's entries back out of this tag, through Fabric's tag removal */
    public TagAppender<T> remove(TagKey<T> tag) {
      delegate.removeTag(tag);
      return this;
    }

    @Override
    public TagAppender<T> remove(ResourceKey<T> element) {
      delegate.remove(element);
      return this;
    }

    /** Adds several tags */
    @SuppressWarnings("unchecked")
    public TagAppender<T> addTags(TagKey<T>... tags) {
      Arrays.stream(tags).forEach(this::addTag);
      return this;
    }

    @Override
    public TagAppender<T> addOptionalTag(TagKey<T> tag) {
      delegate.addOptionalTag(tag);
      return this;
    }

    /** Adds a tag by name that may be missing */
    public TagAppender<T> addOptionalTag(Identifier tag) {
      delegate.getBuilder().addOptionalTag(tag);
      return this;
    }

    /** Adds several tags that may be missing */
    @SuppressWarnings("unchecked")
    public TagAppender<T> addOptionalTags(TagKey<T>... tags) {
      Arrays.stream(tags).forEach(this::addOptionalTag);
      return this;
    }

    /** Makes this tag replace the entries of the packs below it */
    public TagAppender<T> replace() {
      return replace(true);
    }

    /** Sets whether this tag replaces the entries of the packs below it */
    public TagAppender<T> replace(boolean replace) {
      delegate.setReplace(replace);
      return this;
    }

    @Override
    public net.minecraft.tags.TagBuilder getBuilder() {
      return delegate.getBuilder();
    }
  }
}
