package slimeknights.tconstruct.library.modifiers.hook.special;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.state.BlockState;
import com.jaymostinkering.neo.common.ItemAbility;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import java.util.Collection;

/** Interface that allows another modifier to hook into the block transform modifier. */
public interface BlockTransformModifierHook {
  /**
   * Called after a block is successfully transformed
   * @param tool     Tool used in transforming
   * @param modifier Entry calling this hook
   * @param context  Item use context, corresponds to the original targeted position
   * @param state    State before it was transformed
   * @param pos      Position of block that was transformed, may be different from the context
   * @param ability  Action that was performed
   */
  void afterTransformBlock(ToolStackView tool, ModifierEntry modifier, UseOnContext context, BlockState state, BlockPos pos, ItemAbility ability);

  /**
   * Runs the hook after transforming a block
   * @param tool    Tool instance, for running modifier hooks
   * @param context Item use context, corresponds to the original targeted position
   * @param state   State before it was transformed
   * @param pos     Position of block that was transformed, may be different from the context
   * @param ability Ability that was performed
   */
  static void afterTransformBlock(ToolStackView tool, UseOnContext context, BlockState state, BlockPos pos, ItemAbility ability) {
    for (ModifierEntry entry : tool.getModifierList()) {
      entry.getHook(ModifierHooks.BLOCK_TRANSFORM).afterTransformBlock(tool, entry, context, state, pos, ability);
    }
  }

  /** Merger that runs all hooks */
  record AllMerger(Collection<BlockTransformModifierHook> modules) implements BlockTransformModifierHook {
    @Override
    public void afterTransformBlock(ToolStackView tool, ModifierEntry modifier, UseOnContext context, BlockState state, BlockPos pos, ItemAbility ability) {
      for (BlockTransformModifierHook module : modules) {
        module.afterTransformBlock(tool, modifier, context, state, pos, ability);
      }
    }
  }
}
