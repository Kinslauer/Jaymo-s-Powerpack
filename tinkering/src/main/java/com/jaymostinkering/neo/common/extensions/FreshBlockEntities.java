package com.jaymostinkering.neo.common.extensions;

import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * Added to every level: keeps block entities that were just placed or whose chunk just loaded until the level next
 * ticks its block entities, as NeoForge does. {@link IBlockEntityExtension#onLoad()} may look at other blocks, and
 * while a chunk is still loading that waits forever for that same chunk.
 */
public interface FreshBlockEntities {
  /** Has the block entity told of its loading before block entities next tick */
  void jaymostinkering$addFresh(BlockEntity blockEntity);

  /**
   * Forgets a block entity whose chunk unloads before that. A level nobody is in stops ticking its block entities, so
   * land pre-generated on an empty server would otherwise keep every one of them in memory.
   */
  void jaymostinkering$dropFresh(BlockEntity blockEntity);
}
