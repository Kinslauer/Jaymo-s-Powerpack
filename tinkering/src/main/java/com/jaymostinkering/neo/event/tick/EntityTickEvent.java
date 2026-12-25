package com.jaymostinkering.neo.event.tick;

import com.jaymostinkering.neo.bus.ICancellableEvent;
import com.jaymostinkering.neo.event.entity.EntityEvent;
import net.minecraft.world.entity.Entity;

/** Posted around each entity's tick in a level, as NeoForge's EntityTickEvent */
public abstract class EntityTickEvent extends EntityEvent {
  protected EntityTickEvent(Entity entity) {
    super(entity);
  }

  /** Before the entity ticks; cancelling skips its tick */
  public static class Pre extends EntityTickEvent implements ICancellableEvent {
    public Pre(Entity entity) {
      super(entity);
    }
  }

  /** After the entity ticks */
  public static class Post extends EntityTickEvent {
    public Post(Entity entity) {
      super(entity);
    }
  }
}
