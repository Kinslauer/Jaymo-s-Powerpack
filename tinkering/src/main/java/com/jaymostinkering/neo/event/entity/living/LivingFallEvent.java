package com.jaymostinkering.neo.event.entity.living;

import com.jaymostinkering.neo.bus.ICancellableEvent;
import net.minecraft.world.entity.LivingEntity;

/** Posted when a living entity lands, before fall damage, as NeoForge's LivingFallEvent. Cancelling skips the fall. */
public class LivingFallEvent extends LivingEvent implements ICancellableEvent {
  private double distance;
  private float damageMultiplier;

  public LivingFallEvent(LivingEntity entity, double distance, float damageMultiplier) {
    super(entity);
    this.distance = distance;
    this.damageMultiplier = damageMultiplier;
  }

  public double getDistance() {
    return distance;
  }

  public void setDistance(double distance) {
    this.distance = distance;
  }

  public float getDamageMultiplier() {
    return damageMultiplier;
  }

  public void setDamageMultiplier(float damageMultiplier) {
    this.damageMultiplier = damageMultiplier;
  }
}
