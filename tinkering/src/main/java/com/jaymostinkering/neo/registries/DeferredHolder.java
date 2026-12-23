package com.jaymostinkering.neo.registries;

import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import org.jspecify.annotations.Nullable;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * A registry entry that may not exist yet, as NeoForge's DeferredHolder. The game's {@link Holder} is sealed, so this
 * is only a supplier: {@link #getDelegate()} gives the real holder once the entry is registered.
 * @param <R> Registry type
 * @param <T> Entry type
 */
public class DeferredHolder<R, T extends R> implements Supplier<T> {
  protected final ResourceKey<R> key;
  private @Nullable Holder<R> holder;

  public static <R, T extends R> DeferredHolder<R, T> create(ResourceKey<? extends Registry<R>> registryKey, Identifier id) {
    return create(ResourceKey.create(registryKey, id));
  }

  public static <R, T extends R> DeferredHolder<R, T> create(ResourceKey<R> key) {
    return new DeferredHolder<>(key);
  }

  protected DeferredHolder(ResourceKey<R> key) {
    this.key = Objects.requireNonNull(key);
  }

  @SuppressWarnings("unchecked")
  private @Nullable Registry<R> registry() {
    return (Registry<R>) BuiltInRegistries.REGISTRY.getValue(key.registry());
  }

  /** Binds this holder to its registry entry, if there is one */
  protected final void bind(boolean throwOnMissing) {
    if (holder != null) {
      return;
    }
    Registry<R> registry = registry();
    if (registry != null) {
      holder = registry.get(key).<Holder<R>>map(h -> h).orElse(null);
    }
    if (holder == null && throwOnMissing) {
      throw new IllegalStateException("Registry entry " + key + " is not registered yet");
    }
  }

  @Override
  @SuppressWarnings("unchecked")
  public T get() {
    bind(true);
    return (T) Objects.requireNonNull(holder).value();
  }

  public T value() {
    return get();
  }

  /** The game's holder for this entry */
  public Holder<R> getDelegate() {
    bind(true);
    return Objects.requireNonNull(holder);
  }

  public Optional<T> asOptional() {
    bind(false);
    return isBound() ? Optional.of(get()) : Optional.empty();
  }

  public boolean isBound() {
    bind(false);
    return holder != null && holder.isBound();
  }

  public Identifier getId() {
    return key.identifier();
  }

  public ResourceKey<R> getKey() {
    return key;
  }

  public Optional<ResourceKey<R>> unwrapKey() {
    return Optional.of(key);
  }

  public boolean is(Identifier id) {
    return id.equals(key.identifier());
  }

  public boolean is(ResourceKey<R> resourceKey) {
    return resourceKey == key;
  }

  public boolean is(TagKey<R> tag) {
    return getDelegate().is(tag);
  }

  public boolean is(Holder<R> other) {
    return other.is(key);
  }

  @Override
  public boolean equals(Object obj) {
    return this == obj || obj instanceof DeferredHolder<?, ?> other && other.key == key;
  }

  @Override
  public int hashCode() {
    return key.hashCode();
  }

  @Override
  public String toString() {
    return "DeferredHolder{" + key + "}";
  }
}
