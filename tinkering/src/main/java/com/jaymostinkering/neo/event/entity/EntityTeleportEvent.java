package com.jaymostinkering.neo.event.entity;

import com.jaymostinkering.neo.bus.ICancellableEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * An entity about to teleport, as NeoForge's EntityTeleportEvent. Tinkers posts its own kinds (slimes, modifiers, fluid
 * effects) before moving something; cancelling stops the teleport and the target can be moved.
 */
public class EntityTeleportEvent extends EntityEvent implements ICancellableEvent {
  protected double targetX;
  protected double targetY;
  protected double targetZ;

  public EntityTeleportEvent(Entity entity, double targetX, double targetY, double targetZ) {
    super(entity);
    this.targetX = targetX;
    this.targetY = targetY;
    this.targetZ = targetZ;
  }

  public double getTargetX() {
    return targetX;
  }

  public void setTargetX(double targetX) {
    this.targetX = targetX;
  }

  public double getTargetY() {
    return targetY;
  }

  public void setTargetY(double targetY) {
    this.targetY = targetY;
  }

  public double getTargetZ() {
    return targetZ;
  }

  public void setTargetZ(double targetZ) {
    this.targetZ = targetZ;
  }

  public Vec3 getTarget() {
    return new Vec3(targetX, targetY, targetZ);
  }

  public double getPrevX() {
    return getEntity().getX();
  }

  public double getPrevY() {
    return getEntity().getY();
  }

  public double getPrevZ() {
    return getEntity().getZ();
  }

  public Vec3 getPrev() {
    return getEntity().position();
  }

  /** An enderman, shulker or the like teleporting itself */
  public static class EnderEntity extends EntityTeleportEvent {
    private final LivingEntity entityLiving;

    public EnderEntity(LivingEntity entity, double targetX, double targetY, double targetZ) {
      super(entity, targetX, targetY, targetZ);
      this.entityLiving = entity;
    }

    public LivingEntity getEntityLiving() {
      return entityLiving;
    }
  }
}
