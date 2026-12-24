package com.jaymostinkering.neo.common.util;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;

/** Stands in for NeoForge's BlockSnapshot: a block as it was at a place, before a change */
public record BlockSnapshot(ResourceKey<Level> dimension, LevelAccessor level, BlockPos pos, BlockState state) {
  public static BlockSnapshot create(ResourceKey<Level> dimension, LevelAccessor level, BlockPos pos) {
    return new BlockSnapshot(dimension, level, pos.immutable(), level.getBlockState(pos));
  }
}
