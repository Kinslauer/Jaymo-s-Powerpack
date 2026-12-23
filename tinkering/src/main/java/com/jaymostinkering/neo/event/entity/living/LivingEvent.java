package com.jaymostinkering.neo.event.entity.living;

import com.jaymostinkering.neo.event.entity.EntityEvent;
import net.minecraft.world.entity.LivingEntity;

/** An event about a living entity, as NeoForge's LivingEvent */
public abstract class LivingEvent extends EntityEvent {
  private final LivingEntity livingEntity;

  protected LivingEvent(LivingEntity entity) {
    super(entity);
    this.livingEntity = entity;
  }

  @Override
  public LivingEntity getEntity() {
    return livingEntity;
  }
}
