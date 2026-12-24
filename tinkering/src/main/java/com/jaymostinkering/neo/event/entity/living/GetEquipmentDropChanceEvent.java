package com.jaymostinkering.neo.event.entity.living;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;

/** Posted for each equipment slot of a dying mob to change its drop chance, as NeoForge's GetEquipmentDropChanceEvent */
public class GetEquipmentDropChanceEvent extends LivingEvent {
  private final DamageSource killingBlow;
  private final EquipmentSlot slot;
  private final float originalChance;
  private float chance;

  public GetEquipmentDropChanceEvent(LivingEntity entity, DamageSource killingBlow, EquipmentSlot slot, float chance) {
    super(entity);
    this.killingBlow = killingBlow;
    this.slot = slot;
    this.originalChance = this.chance = chance;
  }

  public DamageSource getKillingBlow() {
    return killingBlow;
  }

  public EquipmentSlot getSlot() {
    return slot;
  }

  public float getChance() {
    return chance;
  }

  public void setChance(float chance) {
    this.chance = chance;
  }

  public float getOriginalChance() {
    return originalChance;
  }

  /** Whether the item always drops (chance over 1) */
  public boolean isPreserved() {
    return originalChance > 1;
  }
}
