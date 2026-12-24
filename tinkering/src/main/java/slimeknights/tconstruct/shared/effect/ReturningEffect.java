package slimeknights.tconstruct.shared.effect;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import com.jaymostinkering.neo.common.NeoForge;
import com.jaymostinkering.neo.event.entity.living.MobEffectEvent;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.events.teleport.ReturningTeleportEvent;
import slimeknights.tconstruct.library.utils.TeleportHelper;

public class ReturningEffect extends MobEffect {
  private static final Identifier KEY = TConstruct.getResource("returning");
  public ReturningEffect() {
    super(MobEffectCategory.NEUTRAL, 0xa92dff);
    NeoForge.EVENT_BUS.addListener(MobEffectEvent.Added.class, this::onAdded);
  }

  /** Called to set the return position when the effect is added */
  private void onAdded(MobEffectEvent.Added event) {
    // store entity's current position when the effect is added
    LivingEntity entity = event.getEntity();
    if (!entity.level().isClientSide() && event.getOldEffectInstance() == null && event.getEffectInstance().getEffect().value() == this) {
      entity.setData(TinkerData.RETURNING_TARGET, new GlobalPos(entity.level().dimension(), entity.blockPosition()));
    }
  }

  @Override
  public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
    return duration == 1;
  }

  @Override
  public boolean applyEffectTick(ServerLevel serverLevel, LivingEntity living, int amplifier) {
    GlobalPos target = living.getExistingDataOrNull(TinkerData.RETURNING_TARGET);
    if (target != null && target.dimension().equals(living.level().dimension())) {
      BlockPos pos = target.pos();
      TeleportHelper.tryTeleport(new ReturningTeleportEvent(living, pos.getX(), pos.getY(), pos.getZ()));
    }
    living.removeData(TinkerData.RETURNING_TARGET);
    return true;
  }
}
