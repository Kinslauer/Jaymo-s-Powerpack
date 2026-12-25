package slimeknights.tconstruct.library.modifiers.hook.ranged;

import net.minecraft.core.Holder;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.enchantment.Enchantment;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.tools.component.ModifierEntries;

import java.util.Collection;

/**
 * Allows a modifiable projectile to set the level of an enchantment on kill. Ensures that looting bows/arrows properly use the bow level instead of the main hand level.
 * Called during {@link com.jaymostinkering.neo.event.enchanting.EnchantedEntityLootEvent} which runs in loot tables.
 */
public interface ProjectileEnchantmentModifierHook {
  /**
   * Gets the enchantment level for the given tool
   * @param projectile   Projectile that killed the entity
   * @param modifiers    Modifiers on the projectile
   * @param modifier     Modifier instance
   * @param target       Entity that was hit
   * @param damageSource Damage source that killed the entity
   * @param enchantment  Enchantment being queried
   * @param level        Level before this enchantment makes any changes. May be negative, will be capped to 0+ after the hook runs.
   * @return Enchantment level, typically added to {@code level} instead of replacing it. May be negative, will be capped to 0+ after the hook runs.
   */
  int projectileEnchantmentLevel(Projectile projectile, ModifierEntries modifiers, ModifierEntry modifier, LivingEntity target, DamageSource damageSource, Holder<Enchantment> enchantment, int level);

  /** Merger that combines all modules together */
  record ComposeMerger(Collection<ProjectileEnchantmentModifierHook> modules) implements ProjectileEnchantmentModifierHook {
    @Override
    public int projectileEnchantmentLevel(Projectile projectile, ModifierEntries modifiers, ModifierEntry modifier, LivingEntity target, DamageSource damageSource, Holder<Enchantment> enchantment, int level) {
      for (ProjectileEnchantmentModifierHook module : modules) {
        level = module.projectileEnchantmentLevel(projectile, modifiers, modifier, target, damageSource, enchantment, level);
      }
      return level;
    }
  }
}
