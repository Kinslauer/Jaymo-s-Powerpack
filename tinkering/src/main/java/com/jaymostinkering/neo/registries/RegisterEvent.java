package com.jaymostinkering.neo.registries;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;

import javax.annotation.Nullable;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Stands in for NeoForge's RegisterEvent: posted on the mod bus once for each registry, after the deferred registers
 * have filled it, so listeners can add entries (or things keyed to that moment) by hand.
 */
public final class RegisterEvent {
  private final ResourceKey<? extends Registry<?>> registryKey;
  private final Registry<?> registry;

  public RegisterEvent(ResourceKey<? extends Registry<?>> registryKey, Registry<?> registry) {
    this.registryKey = registryKey;
    this.registry = registry;
  }

  public ResourceKey<? extends Registry<?>> getRegistryKey() {
    return registryKey;
  }

  /** The registry this event is for if the key matches, else null */
  @Nullable
  @SuppressWarnings("unchecked")
  public <T> Registry<T> getRegistry(ResourceKey<? extends Registry<T>> key) {
    return key == registryKey ? (Registry<T>) registry : null;
  }

  /** Registers one entry if this event is for that registry */
  public <T> void register(ResourceKey<? extends Registry<T>> key, Identifier id, Supplier<T> value) {
    Registry<T> found = getRegistry(key);
    if (found != null) {
      Registry.register(found, id, value.get());
    }
  }

  /** Registers entries through a helper if this event is for that registry */
  public <T> void register(ResourceKey<? extends Registry<T>> key, Consumer<RegisterHelper<T>> consumer) {
    Registry<T> found = getRegistry(key);
    if (found != null) {
      consumer.accept((id, value) -> Registry.register(found, id, value));
    }
  }

  /** Registers into one registry */
  @FunctionalInterface
  public interface RegisterHelper<T> {
    void register(Identifier id, T value);
  }

  /** Posts one event for each built-in registry and each stand-in registry, on the given bus */
  @SuppressWarnings({"unchecked", "rawtypes"})
  public static void postAll(com.jaymostinkering.neo.bus.IEventBus bus) {
    for (Registry<?> registry : BuiltInRegistries.REGISTRY) {
      bus.post(new RegisterEvent((ResourceKey) registry.key(), registry));
    }
  }
}
