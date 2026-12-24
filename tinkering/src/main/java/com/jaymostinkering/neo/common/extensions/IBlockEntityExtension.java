package com.jaymostinkering.neo.common.extensions;

/**
 * Block entity hooks NeoForge adds to every block entity, here only for block entities that implement this interface.
 * {@link com.jaymostinkering.neo.NeoEventHooks} calls them from Fabric's block entity events.
 */
public interface IBlockEntityExtension {
  /** Called when the block entity is added to a level, by placing it or by its chunk loading. The level is set by then. */
  default void onLoad() {}
}
