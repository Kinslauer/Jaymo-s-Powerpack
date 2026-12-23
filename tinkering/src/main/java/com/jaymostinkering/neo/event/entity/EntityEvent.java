package com.jaymostinkering.neo.event.entity;

import com.jaymostinkering.neo.bus.Event;
import net.minecraft.world.entity.Entity;

/** An event about an entity, as NeoForge's EntityEvent */
public abstract class EntityEvent extends Event {
  private final Entity entity;

  protected EntityEvent(Entity entity) {
    this.entity = entity;
  }

  public Entity getEntity() {
    return entity;
  }
}
