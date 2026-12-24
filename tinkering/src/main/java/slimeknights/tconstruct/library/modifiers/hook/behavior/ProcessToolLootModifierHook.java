package slimeknights.tconstruct.library.modifiers.hook.behavior;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import java.util.Collection;
import java.util.List;

/**
 * Hook for modifying items in a loot table from a tool.
 * @see ProcessLootModifierHook
 * @see ProcessProjectileLootModifierHook
 */
public interface ProcessToolLootModifierHook {
  /**
   * Called on entity or block loot to allow modifying loot
   * @param tool           Current tool instance
   * @param modifier       Modifier level
   * @param generatedLoot  Current loot list before this modifier
   * @param context        Full loot context
   */
  void processLoot(ToolStackView tool, ModifierEntry modifier, List<ItemStack> generatedLoot, LootContext context);

  /** Merger that runs all hooks */
  record AllMerger(Collection<ProcessToolLootModifierHook> modules) implements ProcessToolLootModifierHook {
    @Override
    public void processLoot(ToolStackView tool, ModifierEntry modifier, List<ItemStack> generatedLoot, LootContext context) {
      for (ProcessToolLootModifierHook module : modules) {
        module.processLoot(tool, modifier, generatedLoot, context);
      }
    }
  }
}
