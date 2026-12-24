package slimeknights.tconstruct.library.modifiers.hook.behavior;

import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.tools.component.ModifierEntries;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import java.util.List;

/**
 * Interface combining {@link ProcessToolLootModifierHook} and {@link ProcessProjectileLootModifierHook} into a single method to simplify implementing both.
 * Useful when the tool and projectile are both not being modified by this method call.
 * TODO: can we ditch this hook in favor of just using GLMs? Just need a loot condition to detect a modifier, and it gives us a lot more flexability
 */
public interface ProcessLootModifierHook extends ProcessToolLootModifierHook, ProcessProjectileLootModifierHook {
  /**
   * Called on entity or block loot to allow modifying loot
   * @param modifiers      Other modifiers on the tool or projectile
   * @param modifier       Modifier level
   * @param generatedLoot  Current loot list before this modifier
   * @param context        Full loot context
   */
  void processLoot(ModifierEntries modifiers, ModifierEntry modifier, List<ItemStack> generatedLoot, LootContext context);

  @Override
  default void processLoot(Projectile projectile, ModifierEntries modifiers, ModifierEntry modifier, List<ItemStack> generatedLoot, LootContext context) {
    processLoot(modifiers, modifier, generatedLoot, context);
  }

  @Override
  default void processLoot(ToolStackView tool, ModifierEntry modifier, List<ItemStack> generatedLoot, LootContext context) {
    processLoot(tool.getModifiers(), modifier, generatedLoot, context);
  }
}
