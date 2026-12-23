package com.jaymostinkering.neo.event.entity.living;

import com.jaymostinkering.neo.bus.ICancellableEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

/** Posted when a living entity is about to die; cancelling keeps it alive, as NeoForge's LivingDeathEvent */
public class LivingDeathEvent extends LivingEvent implements ICancellableEvent {
  private final DamageSource source;

  public LivingDeathEvent(LivingEntity entity, DamageSource source) {
    super(entity);
    this.source = source;
  }

  public DamageSource getSource() {
    return source;
  }
}
