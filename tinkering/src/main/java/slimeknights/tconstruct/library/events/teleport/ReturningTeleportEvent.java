package slimeknights.tconstruct.library.events.teleport;

import net.minecraft.world.entity.LivingEntity;
import com.jaymostinkering.neo.event.entity.EntityTeleportEvent;

/** Event fired when {@link slimeknights.tconstruct.library.TinkerEffects#returning} teleport triggers */
public class ReturningTeleportEvent extends EntityTeleportEvent {
  public ReturningTeleportEvent(LivingEntity entity, double targetX, double targetY, double targetZ) {
    super(entity, targetX, targetY, targetZ);
  }
}
