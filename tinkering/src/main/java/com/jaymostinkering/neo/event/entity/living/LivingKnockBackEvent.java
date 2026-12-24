package com.jaymostinkering.neo.event.entity.living;

import com.jaymostinkering.neo.bus.ICancellableEvent;
import net.minecraft.world.entity.LivingEntity;

/** Posted when a living entity is knocked back, as NeoForge's LivingKnockBackEvent */
public class LivingKnockBackEvent extends LivingEvent implements ICancellableEvent {
  protected float strength;
  protected double ratioX, ratioZ;
  protected final float originalStrength;
  protected final double originalRatioX, originalRatioZ;

  public LivingKnockBackEvent(LivingEntity target, float strength, double ratioX, double ratioZ) {
    super(target);
    this.strength = this.originalStrength = strength;
    this.ratioX = this.originalRatioX = ratioX;
    this.ratioZ = this.originalRatioZ = ratioZ;
  }

  public float getStrength() {
    return strength;
  }

  public void setStrength(float strength) {
    this.strength = strength;
  }

  public double getRatioX() {
    return ratioX;
  }

  public void setRatioX(double ratioX) {
    this.ratioX = ratioX;
  }

  public double getRatioZ() {
    return ratioZ;
  }

  public void setRatioZ(double ratioZ) {
    this.ratioZ = ratioZ;
  }

  public float getOriginalStrength() {
    return originalStrength;
  }
}
