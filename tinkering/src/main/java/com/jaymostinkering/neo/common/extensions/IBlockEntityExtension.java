package com.jaymostinkering.neo.common.extensions;

/**
 * Block entity hooks NeoForge adds to every block entity, here only for block entities that implement this interface.
 * {@link com.jaymostinkering.neo.NeoEventHooks} calls them from Fabric's block entity events.
 */
public interface IBlockEntityExtension {
  /**
   * Called before the level next ticks its block entities, once the block entity was placed or its chunk loaded. Other
   * blocks can be read by then, see {@link FreshBlockEntities}.
   */
  default void onLoad() {}
}
