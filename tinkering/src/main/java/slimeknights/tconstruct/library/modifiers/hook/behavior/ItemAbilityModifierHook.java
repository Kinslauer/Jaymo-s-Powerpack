package slimeknights.tconstruct.library.modifiers.hook.behavior;

import com.jaymostinkering.neo.common.ItemAbility;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import java.util.Collection;

/**
 * Hook that checks if the tool can perform the given action.
 */
public interface ItemAbilityModifierHook {
  /**
   * Checks if the tool can perform the given tool action. If any modifier returns true, the action is assumed to be present
   * @param tool        Tool to check, will never be broken
   * @param modifier    Modifier level
   * @param ability     Ability to check
   * @return  True if the tool can perform the action.
   */
  boolean canPerformAction(ToolStackView tool, ModifierEntry modifier, ItemAbility ability);

  /** Merger that returns true if any of the nested modules returns true */
  record AnyMerger(Collection<ItemAbilityModifierHook> modules) implements ItemAbilityModifierHook {
    @Override
    public boolean canPerformAction(ToolStackView tool, ModifierEntry modifier, ItemAbility ability) {
      for (ItemAbilityModifierHook module : modules) {
        if (module.canPerformAction(tool, modifier, ability)) {
          return true;
        }
      }
      return false;
    }
  }
}
