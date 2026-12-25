package com.jaymostinkering.api;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.hook.build.ConditionalStatModifierHook;
import slimeknights.tconstruct.library.tools.component.ModifierEntries;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;
import slimeknights.tconstruct.library.tools.stat.ToolStats;

/** For another mod's launcher that shoots with a tinkered bow's or crossbow's stats and modifiers without being one. */
public final class TinkerShots {
  private TinkerShots() {}

  /** Gives {@code arrow} the launcher's projectile damage, as a tinkered crossbow's own shot has it. Call before it's shot. */
  public static void damage(ToolStackView launcher, LivingEntity shooter, AbstractArrow arrow) {
    // vanilla arrows have a base damage of 2: that is taken off, and the launcher's added, so arrows that hit harder still do
    float base = (float) (arrow.baseDamage - 2 + launcher.getStats().get(ToolStats.PROJECTILE_DAMAGE));
    arrow.setBaseDamage(ConditionalStatModifierHook.getModifiedStat(launcher, shooter, ToolStats.PROJECTILE_DAMAGE, base));
  }

  /** Makes {@code arrow} hit {@code times} as hard. */
  public static void scaleDamage(AbstractArrow arrow, double times) {
    arrow.setBaseDamage(arrow.baseDamage * times);
  }

  /** Puts the launcher's modifiers on {@code arrow}. Call once it has been shot, before it's added to the level. */
  public static void modifiers(ToolStackView launcher, LivingEntity shooter, ItemStack ammo, AbstractArrow arrow, boolean primary) {
    if (!primary) {
      arrow.setData(TinkerData.PRIMARY_ARROW, false);
    }
    ModifierEntries modifiers = launcher.getModifiers();
    ModifierEntries.add(arrow, modifiers);
    for (ModifierEntry entry : modifiers.modifiers()) {
      entry.getHook(ModifierHooks.PROJECTILE_LAUNCH).onProjectileShoot(launcher, entry, shooter, ammo, arrow, arrow, primary);
    }
  }
}
