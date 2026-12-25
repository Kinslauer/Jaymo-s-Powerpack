package com.jaymostinkering.neo.event.entity.living;

import com.jaymostinkering.neo.bus.ICancellableEvent;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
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

  /** Posted every tick a living entity is updated; cancelling skips its update, as Forge's LivingTickEvent */
  public static class LivingTickEvent extends LivingEvent implements ICancellableEvent {
    public LivingTickEvent(LivingEntity entity) {
      super(entity);
    }
  }

  /** Posted when a living entity jumps, as NeoForge's LivingJumpEvent */
  public static class LivingJumpEvent extends LivingEvent {
    public LivingJumpEvent(LivingEntity entity) {
      super(entity);
    }
  }

  /** Posted when something checks how visible a living entity is, as NeoForge's LivingVisibilityEvent */
  public static class LivingVisibilityEvent extends LivingEvent {
    private double visibilityModifier;
    @Nullable
    private final Entity lookingEntity;

    public LivingVisibilityEvent(LivingEntity entity, @Nullable Entity lookingEntity, double originalMultiplier) {
      super(entity);
      this.visibilityModifier = originalMultiplier;
      this.lookingEntity = lookingEntity;
    }

    /** Multiplies how visible the entity is */
    public void modifyVisibility(double modifier) {
      visibilityModifier *= modifier;
    }

    public double getVisibilityModifier() {
      return Math.max(visibilityModifier, 0);
    }

    @Nullable
    public Entity getLookingEntity() {
      return lookingEntity;
    }
  }
}
