package com.jaymostinkering.neo.event.entity.living;

import com.jaymostinkering.neo.bus.ICancellableEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

/**
 * Posted when a held item that blocks attacks (a shield) is about to block damage, as NeoForge's
 * LivingShieldBlockEvent. Listeners may lower how much is blocked, change the damage the shield takes or stop the block.
 */
public class LivingShieldBlockEvent extends LivingEvent implements ICancellableEvent {
  private final DamageSource source;
  private final float originalDamage;
  private float blockedDamage;
  private float shieldDamage = -1;
  private final boolean originalBlocked;
  private boolean blocked;

  public LivingShieldBlockEvent(LivingEntity blocker, DamageSource source, float damage, float blockedDamage, boolean originalBlocked) {
    super(blocker);
    this.source = source;
    this.originalDamage = damage;
    this.blockedDamage = blockedDamage;
    this.originalBlocked = originalBlocked;
    this.blocked = originalBlocked;
  }

  public DamageSource getDamageSource() {
    return source;
  }

  /** The damage before the shield */
  public float getOriginalBlockedDamage() {
    return originalDamage;
  }

  public float getBlockedDamage() {
    return Math.min(blockedDamage, originalDamage);
  }

  public void setBlockedDamage(float blocked) {
    this.blockedDamage = Mth.clamp(blocked, 0, originalDamage);
  }

  /** Damage the shield takes, or the blocked damage if not set */
  public float shieldDamage() {
    if (blocked) {
      return shieldDamage >= 0 ? shieldDamage : getBlockedDamage();
    }
    return 0;
  }

  public void setShieldDamage(float damage) {
    this.shieldDamage = damage;
  }

  public boolean getOriginalBlock() {
    return originalBlocked;
  }

  public boolean getBlocked() {
    return blocked;
  }

  public void setBlocked(boolean blocked) {
    this.blocked = blocked;
  }
}
