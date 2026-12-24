package com.jaymostinkering.neo.common.extensions;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathType;
import org.jspecify.annotations.Nullable;

/**
 * Block hooks NeoForge adds to every block, here only for blocks that implement this interface.
 * The game calls them through the mixins in {@code com.jaymostinkering.mixin.block}.
 */
public interface IBlockExtension {
  /**
   * Called on the server when a state of this block is replaced, also by another state of the same block.
   * The level already holds the new state, and the block entity is still there. The game removes the block entity itself when the block changes.
   */
  default void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {}

  /** How mobs path over this block, or null to let the game decide. The mob is null, as the game's lookup does not know it. */
  @Nullable
  default PathType getBlockPathType(BlockState state, BlockGetter level, BlockPos pos, @Nullable Mob mob) {
    return null;
  }

  /** If true, a piston moving this block throws entities like a slime block does */
  default boolean isSlimeBlock(BlockState state) {
    return false;
  }

  /** If true, a piston moving this block also moves the blocks around it */
  default boolean isStickyBlock(BlockState state) {
    return false;
  }

  /** If true, this block lets the other block stick to it when a piston moves either. Both blocks have to agree. */
  default boolean canStickTo(BlockState state, BlockState other) {
    return defaultCanStickTo(state, other);
  }

  /** Colour this block gives a beacon beam passing through it, or null to use the dye colour of a beacon beam block */
  @Nullable
  default Integer getBeaconColorMultiplier(BlockState state, LevelReader level, BlockPos pos, BlockPos beaconPos) {
    return null;
  }


  /* Lookups for any block */

  /** Checks if a piston moving the block throws entities */
  static boolean slime(BlockState state) {
    return state.is(Blocks.SLIME_BLOCK) || state.getBlock() instanceof IBlockExtension block && block.isSlimeBlock(state);
  }

  /** Checks if a piston moving the block also moves the blocks around it */
  static boolean sticky(BlockState state) {
    return state.is(Blocks.SLIME_BLOCK) || state.is(Blocks.HONEY_BLOCK) || state.getBlock() instanceof IBlockExtension block && block.isStickyBlock(state);
  }

  /** The game's own rule: slime and honey never stick to each other, anything else sticks if either is sticky */
  static boolean defaultCanStickTo(BlockState state, BlockState other) {
    if (state.is(Blocks.HONEY_BLOCK) && other.is(Blocks.SLIME_BLOCK) || state.is(Blocks.SLIME_BLOCK) && other.is(Blocks.HONEY_BLOCK)) {
      return false;
    }
    return sticky(state) || sticky(other);
  }

  /** Checks if the two blocks stick together when a piston moves either */
  static boolean stickTogether(BlockState first, BlockState second) {
    return sticksTo(first, second) && sticksTo(second, first);
  }

  private static boolean sticksTo(BlockState state, BlockState other) {
    return state.getBlock() instanceof IBlockExtension block ? block.canStickTo(state, other) : defaultCanStickTo(state, other);
  }
}
