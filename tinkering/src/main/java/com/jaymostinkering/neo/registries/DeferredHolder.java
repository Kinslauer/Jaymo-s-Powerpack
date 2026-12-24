package com.jaymostinkering.neo.registries;

import com.mojang.datafixers.util.Either;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderOwner;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import org.jspecify.annotations.Nullable;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * A registry entry that may not exist yet, as NeoForge's DeferredHolder. The game's {@link Holder} is sealed, but
 * {@link Holder.Reference} is open, so this is a reference that hands every question to the registry's own holder
 * once the entry is registered ({@link #getDelegate()}). It can be passed anywhere a holder is wanted.
 * @param <R> Registry type
 * @param <T> Entry type
 */
public class DeferredHolder<R, T extends R> extends Holder.Reference<R> implements Supplier<T> {
  /** Owner for the unbound holder; serialisation checks go to the bound holder's real owner */
  private static final HolderOwner<?> UNBOUND_OWNER = new HolderOwner<>() {};

  protected final ResourceKey<R> key;
  private @Nullable Holder<R> holder;

  public static <R, T extends R> DeferredHolder<R, T> create(ResourceKey<? extends Registry<R>> registryKey, Identifier id) {
    return create(ResourceKey.create(registryKey, id));
  }

  public static <R, T extends R> DeferredHolder<R, T> create(ResourceKey<R> key) {
    return new DeferredHolder<>(key);
  }

  @SuppressWarnings("unchecked")
  protected DeferredHolder(ResourceKey<R> key) {
    super(Type.STAND_ALONE, (HolderOwner<R>) UNBOUND_OWNER, Objects.requireNonNull(key), null);
    this.key = key;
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

  @Override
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

  @Override
  public boolean isBound() {
    bind(false);
    return holder != null && holder.isBound();
  }

  @Override
  public boolean areComponentsBound() {
    bind(false);
    return holder != null && holder.areComponentsBound();
  }

  public Identifier getId() {
    return key.identifier();
  }

  public ResourceKey<R> getKey() {
    return key;
  }

  @Override
  public ResourceKey<R> key() {
    return key;
  }

  @Override
  public Optional<ResourceKey<R>> unwrapKey() {
    return Optional.of(key);
  }

  @Override
  public Either<ResourceKey<R>, R> unwrap() {
    return Either.left(key);
  }

  @Override
  public Holder.Kind kind() {
    return Holder.Kind.REFERENCE;
  }

  @Override
  public boolean is(Identifier id) {
    return id.equals(key.identifier());
  }

  @Override
  public boolean is(ResourceKey<R> resourceKey) {
    return resourceKey == key;
  }

  @Override
  public boolean is(Predicate<ResourceKey<R>> predicate) {
    return predicate.test(key);
  }

  @Override
  public boolean is(TagKey<R> tag) {
    return getDelegate().is(tag);
  }

  @Override
  public boolean is(Holder<R> other) {
    return other.is(key);
  }

  @Override
  public Stream<TagKey<R>> tags() {
    return getDelegate().tags();
  }

  @Override
  public DataComponentMap components() {
    return getDelegate().components();
  }

  @Override
  public boolean canSerializeIn(HolderOwner<R> owner) {
    return getDelegate().canSerializeIn(owner);
  }

  @Override
  public boolean equals(Object obj) {
    return this == obj || obj instanceof Holder<?> other && other.kind() == Holder.Kind.REFERENCE && other.unwrapKey().orElse(null) == key;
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
