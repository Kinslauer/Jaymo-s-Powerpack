package slimeknights.tconstruct.library.modifiers.hook.behavior;

import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.tools.component.ModifierEntries;

import java.util.Collection;
import java.util.List;

/**
 * Hook for modifying items in a loot table from a projectile kill.
 * @see ProcessLootModifierHook
 * @see ProcessToolLootModifierHook
 */
public interface ProcessProjectileLootModifierHook {
  /**
   * Called on entity or block loot to allow modifying loot
   * @param projectile     Projectile instance
   * @param modifiers      Projectile modifiers
   * @param modifier       Modifier level
   * @param generatedLoot  Current loot list before this modifier
   * @param context        Full loot context
   */
  void processLoot(Projectile projectile, ModifierEntries modifiers, ModifierEntry modifier, List<ItemStack> generatedLoot, LootContext context);

  /** Merger that runs all hooks */
  record AllMerger(Collection<ProcessProjectileLootModifierHook> modules) implements ProcessProjectileLootModifierHook {
    @Override
    public void processLoot(Projectile projectile, ModifierEntries modifiers, ModifierEntry modifier, List<ItemStack> generatedLoot, LootContext context) {
      for (ProcessProjectileLootModifierHook module : modules) {
        module.processLoot(projectile, modifiers, modifier, generatedLoot, context);
      }
    }
  }
}
