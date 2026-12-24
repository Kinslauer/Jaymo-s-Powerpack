package com.jaymostinkering.neo.capabilities;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

import java.util.function.BooleanSupplier;

/**
 * A capability looked up at one place, as NeoForge's BlockCapabilityCache. NeoForge keeps the result until the block
 * changes; this looks it up on each call instead (nothing here hears when blocks change), and calls the invalidation
 * listener when the result is a different object from last time.
 */
public final class BlockCapabilityCache<T, C> {
  private final BlockCapability<T, C> capability;
  private final ServerLevel level;
  private final BlockPos pos;
  private final C context;
  private final BooleanSupplier isValid;
  private final Runnable invalidationListener;
  @Nullable
  private T last;

  private BlockCapabilityCache(BlockCapability<T, C> capability, ServerLevel level, BlockPos pos, C context, BooleanSupplier isValid, Runnable invalidationListener) {
    this.capability = capability;
    this.level = level;
    this.pos = pos.immutable();
    this.context = context;
    this.isValid = isValid;
    this.invalidationListener = invalidationListener;
  }

  public static <T, C> BlockCapabilityCache<T, C> create(BlockCapability<T, C> capability, ServerLevel level, BlockPos pos, C context) {
    return new BlockCapabilityCache<>(capability, level, pos, context, () -> true, () -> {});
  }

  public static <T, C> BlockCapabilityCache<T, C> create(BlockCapability<T, C> capability, ServerLevel level, BlockPos pos, C context, BooleanSupplier isValid, Runnable invalidationListener) {
    return new BlockCapabilityCache<>(capability, level, pos, context, isValid, invalidationListener);
  }

  public ServerLevel level() {
    return level;
  }

  public BlockPos pos() {
    return pos;
  }

  public C context() {
    return context;
  }

  /** The capability now at the place, or null when nothing offers it or its chunk is not loaded */
  @Nullable
  public T getCapability() {
    T found = level.isLoaded(pos) ? capability.getCapability(level, pos, context) : null;
    if (found != last) {
      boolean hadOne = last != null;
      last = found;
      if (hadOne && isValid.getAsBoolean()) {
        invalidationListener.run();
      }
    }
    return found;
  }
}
