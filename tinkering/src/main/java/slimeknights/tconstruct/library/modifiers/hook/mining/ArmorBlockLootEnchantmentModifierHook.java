package slimeknights.tconstruct.library.modifiers.hook.mining;

import net.minecraft.core.Holder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.enchantment.Enchantment;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.tools.context.BlockLootContext;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import java.util.Collection;

/**
 * Hook run during {@link com.jaymostinkering.neo.event.enchanting.EnchantedBlockLootEvent} to allow modifying loot enchantment levels.
 */
public interface ArmorBlockLootEnchantmentModifierHook {
  /**
   * Gets the enchantment level for the given tool
   *
   * @param tool        Tool instance
   * @param modifier    Modifier instance
   * @param context     Mining context
   * @param slot        Slot being queried
   * @param enchantment Enchantment being queried
   * @param level       Level before this enchantment makes any changes. May be negative, will be capped to 0+ after the hook runs.
   * @return Enchantment level, typically added to {@code level} instead of replacing it. May be negative, will be capped to 0+ after the hook runs.
   */
  int lootEnchantmentLevel(ToolStackView tool, ModifierEntry modifier, BlockLootContext context, EquipmentSlot slot, Holder<Enchantment> enchantment, int level);

  /** Merger that combines all modules together */
  record ComposeMerger(Collection<ArmorBlockLootEnchantmentModifierHook> modules) implements ArmorBlockLootEnchantmentModifierHook {
    @Override
    public int lootEnchantmentLevel(ToolStackView tool, ModifierEntry modifier, BlockLootContext context, EquipmentSlot slot, Holder<Enchantment> enchantment, int level) {
      for (ArmorBlockLootEnchantmentModifierHook module : modules) {
        level = module.lootEnchantmentLevel(tool, modifier, context, slot, enchantment, level);
      }
      return level;
    }
  }
}
