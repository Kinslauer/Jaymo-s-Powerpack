package com.jaymostinkering.neo.event.entity.living;

import com.jaymostinkering.neo.bus.ICancellableEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

/**
 * Posted on the server just before armour reduces damage a living entity takes, as Forge's LivingHurtEvent.
 * Listeners may change the amount; cancelling, or an amount of 0 or less, stops the damage.
 */
public class LivingHurtEvent extends LivingEvent implements ICancellableEvent {
  private final DamageSource source;
  private float amount;

  public LivingHurtEvent(LivingEntity entity, DamageSource source, float amount) {
    super(entity);
    this.source = source;
    this.amount = amount;
  }

  public DamageSource getSource() {
    return source;
  }

  public float getAmount() {
    return amount;
  }

  public void setAmount(float amount) {
    this.amount = amount;
  }
}
