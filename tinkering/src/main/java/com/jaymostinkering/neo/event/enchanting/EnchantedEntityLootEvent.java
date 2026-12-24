package com.jaymostinkering.neo.event.enchanting;

import com.jaymostinkering.neo.event.entity.living.LivingEvent;
import net.minecraft.core.Holder;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.enchantment.Enchantment;
import org.jetbrains.annotations.Nullable;

/**
 * Changes the level of an enchantment used by a mob's loot table (looting), as NeoForge's EnchantedEntityLootEvent.
 * The entity is the mob dropping the loot; it is posted even when nothing living made the kill, with a level of 0.
 */
public class EnchantedEntityLootEvent extends LivingEvent {
  private final DamageSource damageSource;
  private final Holder<Enchantment> enchantment;
  private int level;

  public EnchantedEntityLootEvent(LivingEntity entity, DamageSource damageSource, Holder<Enchantment> enchantment, int level) {
    super(entity);
    this.damageSource = damageSource;
    this.enchantment = enchantment;
    this.level = level;
  }

  public DamageSource getDamageSource() {
    return damageSource;
  }

  public Holder<Enchantment> getEnchantment() {
    return enchantment;
  }

  /** Whoever caused the damage that killed the mob, if anyone */
  @Nullable
  public Entity getAttacker() {
    return damageSource.getEntity();
  }

  public int getEnchantmentLevel() {
    return level;
  }

  public void setEnchantmentLevel(int level) {
    this.level = Math.max(0, level);
  }
}
