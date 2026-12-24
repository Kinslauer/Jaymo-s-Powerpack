package slimeknights.tconstruct.library.modifiers.hook.combat;

import net.minecraft.core.Holder;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.enchantment.Enchantment;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.tools.context.EntityLootContext;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import javax.annotation.Nullable;
import java.util.Collection;

/**
 * Hook run during {@link com.jaymostinkering.neo.event.enchanting.EnchantedEntityLootEvent} to allow modifying loot enchantment levels.
 */
public interface EntityLootEnchantmentModifierHook {
  /**
   * Gets the enchantment level for the given tool
   * @param tool         Tool instance
   * @param modifier     Modifier instance
   * @param context      Context with information about the killer and attacker.
   * @param slot         Slot being queried. May be different from {@link EntityLootContext#getLootingSlot()} which contains the slot that killed the entity.
   * @param enchantment  Enchantment being queried
   * @param level        Level before this enchantment makes any changes. May be negative, will be capped to 0+ after the hook runs.
   * @return Enchantment level, typically added to {@code level} instead of replacing it. May be negative, will be capped to 0+ after the hook runs.
   */
  int lootEnchantmentLevel(ToolStackView tool, ModifierEntry modifier, EntityLootContext context, EquipmentSlot slot, Holder<Enchantment> enchantment, int level);

  /** Gets the enchantment level for the given context */
  static int getEnchantmentLevel(LivingEntity holder, @Nullable EquipmentSlot lootingSlot, LivingEntity target, DamageSource source, Holder<Enchantment> enchantment, int level) {
    // iterate the context for conditional levels
    EntityLootContext context = new EntityLootContext(holder, lootingSlot, target, source);
    for (EquipmentSlot slot : EquipmentSlot.values()) {
      // just running on all slots, if the main hand wants to do this they can filter it
      ToolStackView tool = context.getToolInSlot(slot);
      if (tool != null) {
        for (ModifierEntry entry : tool.getModifiers()) {
          level = entry.getHook(ModifierHooks.ENTITY_LOOT_ENCHANTMENT).lootEnchantmentLevel(tool, entry, context, slot, enchantment, level);
        }
      }
    }
    return level;
  }

  /** Merger that combines all modules together */
  record ComposeMerger(Collection<EntityLootEnchantmentModifierHook> modules) implements EntityLootEnchantmentModifierHook {
    @Override
    public int lootEnchantmentLevel(ToolStackView tool, ModifierEntry modifier, EntityLootContext context, EquipmentSlot slot, Holder<Enchantment> enchantment, int level) {
      for (EntityLootEnchantmentModifierHook module : modules) {
        level = module.lootEnchantmentLevel(tool, modifier, context, slot, enchantment, level);
      }
      return level;
    }
  }
}
