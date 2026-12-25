package com.jaymostinkering.neo.event.entity.living;

import com.jaymostinkering.neo.bus.ICancellableEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

/** Posted with the experience a dying entity drops, as NeoForge's LivingExperienceDropEvent */
public class LivingExperienceDropEvent extends LivingEvent implements ICancellableEvent {
  @Nullable
  private final Player attackingPlayer;
  private final int originalExperiencePoints;
  private int droppedExperiencePoints;

  public LivingExperienceDropEvent(LivingEntity entity, @Nullable Player attackingPlayer, int originalExperience) {
    super(entity);
    this.attackingPlayer = attackingPlayer;
    this.originalExperiencePoints = this.droppedExperiencePoints = originalExperience;
  }

  public int getDroppedExperience() {
    return droppedExperiencePoints;
  }

  public void setDroppedExperience(int droppedExperience) {
    this.droppedExperiencePoints = droppedExperience;
  }

  @Nullable
  public Player getAttackingPlayer() {
    return attackingPlayer;
  }

  public int getOriginalExperience() {
    return originalExperiencePoints;
  }
}
