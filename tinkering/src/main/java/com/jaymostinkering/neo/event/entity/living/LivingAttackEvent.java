package com.jaymostinkering.neo.event.entity.living;

import com.jaymostinkering.neo.bus.ICancellableEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

/**
 * Posted on the server when something starts to hurt a living entity, before any armour, as Forge's LivingAttackEvent.
 * Cancelling stops the hurt.
 */
public class LivingAttackEvent extends LivingEvent implements ICancellableEvent {
  private final DamageSource source;
  private final float amount;

  public LivingAttackEvent(LivingEntity entity, DamageSource source, float amount) {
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
}
