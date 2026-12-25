package com.jaymostinkering.neo.common;

import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentHolder;
import net.minecraft.core.component.DataComponentType;
import org.jspecify.annotations.Nullable;

import java.util.function.BiFunction;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * Something whose data components can be changed, as NeoForge's MutableDataComponentHolder. Loom injects this into
 * {@code ItemStack} (see fabric.mod.json), whose own set and remove methods fill in the abstract ones. The default
 * methods take a supplier, such as a deferred holder, so registered component types can be passed before they are
 * looked up, as NeoForge allows.
 */
public interface MutableDataComponentHolder extends DataComponentHolder {
  <T> @Nullable T set(DataComponentType<T> type, @Nullable T value);

  <T> @Nullable T remove(DataComponentType<? extends T> type);

  void applyComponents(DataComponentPatch patch);

  void applyComponents(DataComponentMap components);

  default <T> @Nullable T get(Supplier<? extends DataComponentType<? extends T>> type) {
    return get(type.get());
  }

  default <T> T getOrDefault(Supplier<? extends DataComponentType<? extends T>> type, T defaultValue) {
    return getOrDefault(type.get(), defaultValue);
  }

  default boolean has(Supplier<? extends DataComponentType<?>> type) {
    return has(type.get());
  }

  default <T> @Nullable T set(Supplier<? extends DataComponentType<T>> type, @Nullable T value) {
    return set(type.get(), value);
  }

  default <T> @Nullable T remove(Supplier<? extends DataComponentType<? extends T>> type) {
    return remove(type.get());
  }

  default <T> @Nullable T update(Supplier<? extends DataComponentType<T>> type, T defaultValue, UnaryOperator<T> updater) {
    DataComponentType<T> component = type.get();
    return set(component, updater.apply(getOrDefault(component, defaultValue)));
  }

  default <T, U> @Nullable T update(Supplier<? extends DataComponentType<T>> type, T defaultValue, U value, BiFunction<T, U, T> updater) {
    DataComponentType<T> component = type.get();
    return set(component, updater.apply(getOrDefault(component, defaultValue), value));
  }
}
