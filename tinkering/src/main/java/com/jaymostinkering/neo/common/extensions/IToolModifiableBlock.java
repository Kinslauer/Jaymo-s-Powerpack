package com.jaymostinkering.neo.common.extensions;

import com.jaymostinkering.neo.common.ItemAbility;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * A block that changes when a tool is used on it, as NeoForge's {@code getToolModifiedState}. 26.3 strips, flattens
 * and tills through data-driven block transformers, so {@link com.jaymostinkering.neo.NeoEventHooks} calls this when
 * an item carrying the vanilla axe, shovel or hoe transformer is used on the block.
 */
public interface IToolModifiableBlock {
  /**
   * Gets the state the block turns into
   * @param state     Current state
   * @param context   Use context
   * @param ability   What the tool is doing, such as {@code AXE_STRIP}
   * @param simulate  If true, nothing should change in the world
   * @return  New state, or null if this tool does nothing here
   */
  @Nullable BlockState getToolModifiedState(BlockState state, UseOnContext context, ItemAbility ability, boolean simulate);
}
