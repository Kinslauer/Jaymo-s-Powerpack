package com.jaymostinkering.neo.event.entity;

import com.jaymostinkering.neo.bus.ICancellableEvent;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.HitResult;

/** Posted when a projectile hits something, as NeoForge's ProjectileImpactEvent. Cancelling lets it pass through. */
public class ProjectileImpactEvent extends EntityEvent implements ICancellableEvent {
  private final HitResult ray;
  private final Projectile projectile;

  public ProjectileImpactEvent(Projectile projectile, HitResult ray) {
    super(projectile);
    this.ray = ray;
    this.projectile = projectile;
  }

  public HitResult getRayTraceResult() {
    return ray;
  }

  public Projectile getProjectile() {
    return projectile;
  }
}
