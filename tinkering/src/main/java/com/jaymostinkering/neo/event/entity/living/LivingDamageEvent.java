package com.jaymostinkering.neo.event.entity.living;

import com.jaymostinkering.neo.bus.ICancellableEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

/**
 * Posted on the server once armour, enchantments and absorption have reduced damage, just before health is
 * lost, as Forge's LivingDamageEvent. Listeners may change the amount; cancelling makes it 0.
 */
public class LivingDamageEvent extends LivingEvent implements ICancellableEvent {
  private final DamageSource source;
  private float amount;

  public LivingDamageEvent(LivingEntity entity, DamageSource source, float amount) {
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
