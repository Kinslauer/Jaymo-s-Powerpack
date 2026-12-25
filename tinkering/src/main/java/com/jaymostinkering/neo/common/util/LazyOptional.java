package com.jaymostinkering.neo.common.util;

import com.jaymostinkering.neo.capabilities.BlockCapability;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * A capability that may stop being valid, as Forge's LazyOptional: holders of it add a listener to hear when it is
 * invalidated. Kept for the smeltery's fuel and alloy code, which caches its neighbours' tanks.
 * {@link #ofBlock} looks a block capability up and invalidates the result when that block entity is removed, as
 * Forge did; see {@link #invalidateAll(BlockEntity)}.
 */
public final class LazyOptional<T> {
  private static final LazyOptional<Void> EMPTY = new LazyOptional<>(null);
  /** Optionals handed out per block entity, invalidated when it goes */
  private static final Map<BlockEntity, List<LazyOptional<?>>> BY_BLOCK_ENTITY = Collections.synchronizedMap(new WeakHashMap<>());

  @Nullable
  private Supplier<T> supplier;
  @Nullable
  private T resolved;
  private final List<NonNullConsumer<LazyOptional<T>>> listeners = new ArrayList<>();
  private boolean valid;

  private LazyOptional(@Nullable Supplier<T> supplier) {
    this.supplier = supplier;
    this.valid = supplier != null;
  }

  public static <T> LazyOptional<T> of(@Nullable Supplier<T> supplier) {
    return supplier == null ? empty() : new LazyOptional<>(supplier);
  }

  @SuppressWarnings("unchecked")
  public static <T> LazyOptional<T> empty() {
    return (LazyOptional<T>) EMPTY;
  }

  /**
   * Looks the capability up on the given block entity. The result is invalidated when the block entity is removed or
   * {@link #invalidateAll(BlockEntity)} is called for it.
   */
  public static <T> LazyOptional<T> ofBlock(BlockEntity blockEntity, BlockCapability<T, Direction> capability, @Nullable Direction side) {
    if (blockEntity.getLevel() == null || blockEntity.isRemoved()) {
      return empty();
    }
    T found = capability.getCapability(blockEntity.getLevel(), blockEntity.getBlockPos(), blockEntity.getBlockState(), blockEntity, side);
    if (found == null) {
      return empty();
    }
    LazyOptional<T> optional = new LazyOptional<>(() -> found);
    BY_BLOCK_ENTITY.computeIfAbsent(blockEntity, be -> new ArrayList<>()).add(optional);
    return optional;
  }

  /** Invalidates every optional {@link #ofBlock} gave out for this block entity */
  public static void invalidateAll(BlockEntity blockEntity) {
    List<LazyOptional<?>> optionals = BY_BLOCK_ENTITY.remove(blockEntity);
    if (optionals != null) {
      for (LazyOptional<?> optional : optionals) {
        optional.invalidate();
      }
    }
  }

  @Nullable
  private T getValue() {
    if (!valid) {
      return null;
    }
    if (resolved == null && supplier != null) {
      resolved = Objects.requireNonNull(supplier.get(), "Capability supplier gave null");
    }
    return resolved;
  }

  public boolean isPresent() {
    return valid;
  }

  public void ifPresent(NonNullConsumer<? super T> consumer) {
    T value = getValue();
    if (value != null) {
      consumer.accept(value);
    }
  }

  public <U> Optional<U> map(Function<? super T, ? extends U> mapper) {
    T value = getValue();
    return value == null ? Optional.empty() : Optional.ofNullable(mapper.apply(value));
  }

  public Optional<T> filter(Predicate<? super T> predicate) {
    T value = getValue();
    return value != null && predicate.test(value) ? Optional.of(value) : Optional.empty();
  }

  public Optional<T> resolve() {
    return Optional.ofNullable(getValue());
  }

  public T orElse(T other) {
    T value = getValue();
    return value != null ? value : other;
  }

  public T orElseGet(Supplier<? extends T> other) {
    T value = getValue();
    return value != null ? value : other.get();
  }

  @SuppressWarnings("unchecked")
  public <X> LazyOptional<X> cast() {
    return (LazyOptional<X>) this;
  }

  /** Adds a listener run once when this is invalidated, or at once if it already is */
  public void addListener(NonNullConsumer<LazyOptional<T>> listener) {
    if (isPresent()) {
      listeners.add(listener);
    } else {
      listener.accept(this);
    }
  }

  public void removeListener(NonNullConsumer<LazyOptional<T>> listener) {
    listeners.remove(listener);
  }

  /** Marks this as no longer valid and tells its listeners */
  public void invalidate() {
    if (valid) {
      valid = false;
      supplier = null;
      resolved = null;
      List<NonNullConsumer<LazyOptional<T>>> toRun = new ArrayList<>(listeners);
      listeners.clear();
      for (NonNullConsumer<LazyOptional<T>> listener : toRun) {
        listener.accept(this);
      }
    }
  }
}
