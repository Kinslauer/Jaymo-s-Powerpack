package slimeknights.tconstruct.library.tools.definition.module.build;

import com.jaymostinkering.neo.common.ItemAbility;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import java.util.Collection;

/** Hook that checks if the tool has the given ability */
public interface ItemAbilityToolHook {
  /**
   * Checks if the tool can perform the given tool action. If any modifier returns true, the action is assumed to be present
   * @param tool     Tool to check, will never be broken
   * @param ability  Ability to check
   * @return  True if the tool can perform the action.
   */
  boolean canPerformAction(ToolStackView tool, ItemAbility ability);

  /** Merger that returns true if any of the nested modules returns true */
  record AnyMerger(Collection<ItemAbilityToolHook> modules) implements ItemAbilityToolHook {
    @Override
    public boolean canPerformAction(ToolStackView tool, ItemAbility ability) {
      for (ItemAbilityToolHook module : modules) {
        if (module.canPerformAction(tool, ability)) {
          return true;
        }
      }
      return false;
    }
  }
}
