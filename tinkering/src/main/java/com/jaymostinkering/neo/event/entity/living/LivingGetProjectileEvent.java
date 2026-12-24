package com.jaymostinkering.neo.event.entity.living;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** Posted when a living entity looks for ammunition for a weapon, as NeoForge's LivingGetProjectileEvent */
public class LivingGetProjectileEvent extends LivingEvent {
  private final ItemStack projectileWeaponItemStack;
  private ItemStack projectileItemStack;

  public LivingGetProjectileEvent(LivingEntity entity, ItemStack projectileWeaponItemStack, ItemStack ammo) {
    super(entity);
    this.projectileWeaponItemStack = projectileWeaponItemStack;
    this.projectileItemStack = ammo;
  }

  public ItemStack getProjectileWeaponItemStack() {
    return projectileWeaponItemStack;
  }

  public ItemStack getProjectileItemStack() {
    return projectileItemStack;
  }

  public void setProjectileItemStack(ItemStack projectileItemStack) {
    this.projectileItemStack = projectileItemStack;
  }
}
