package com.jaymostinkering.neo.common.extensions;

import com.jaymostinkering.neo.capabilities.BlockCapability;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** Capability lookups on levels, as NeoForge's ILevelExtension */
public interface ILevelExtension {
  @Nullable
  default <T, C> T getCapability(BlockCapability<T, C> capability, BlockPos pos, @Nullable C context) {
    return capability.getCapability((Level) (Object) this, pos, context);
  }

  @Nullable
  default <T, C> T getCapability(BlockCapability<T, C> capability, BlockPos pos, @Nullable BlockState state, @Nullable BlockEntity blockEntity, @Nullable C context) {
    return capability.getCapability((Level) (Object) this, pos, state, blockEntity, context);
  }

  /** NeoForge clears its capability caches here; lookups here are never cached, so there is nothing to clear */
  default void invalidateCapabilities(BlockPos pos) {}
}
