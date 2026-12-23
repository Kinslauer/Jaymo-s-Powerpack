package com.jaymostinkering.neo.event.entity.player;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/** Decides whether a player's attack is a critical hit and how strong, as NeoForge's CriticalHitEvent */
public class CriticalHitEvent extends PlayerEvent {
  private final Entity target;
  private final float vanillaDmgMultiplier;
  private final boolean isVanillaCritical;
  private float dmgMultiplier;
  private boolean isCriticalHit;
  private boolean disableSweep = true;

  public CriticalHitEvent(Player player, Entity target, float dmgMultiplier, boolean isCriticalHit) {
    super(player);
    this.target = target;
    this.dmgMultiplier = this.vanillaDmgMultiplier = dmgMultiplier;
    this.isCriticalHit = this.isVanillaCritical = isCriticalHit;
  }

  public Entity getTarget() {
    return target;
  }

  public float getDamageMultiplier() {
    return dmgMultiplier;
  }

  public void setDamageMultiplier(float dmgMultiplier) {
    this.dmgMultiplier = dmgMultiplier;
  }

  public boolean isCriticalHit() {
    return isCriticalHit;
  }

  public void setCriticalHit(boolean isCriticalHit) {
    this.isCriticalHit = isCriticalHit;
  }

  public float getVanillaMultiplier() {
    return vanillaDmgMultiplier;
  }

  public boolean isVanillaCritical() {
    return isVanillaCritical;
  }

  public boolean disableSweep() {
    return disableSweep;
  }

  public void setDisableSweep(boolean disableSweep) {
    this.disableSweep = disableSweep;
  }
}
