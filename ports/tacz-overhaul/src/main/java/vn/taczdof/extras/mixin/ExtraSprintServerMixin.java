package vn.taczdof.extras.mixin;

import com.tacz.guns.api.entity.ReloadState.StateType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import vn.taczdof.extras.ExtraOptions;

@Mixin(targets = "com.tacz.guns.entity.shooter.LivingEntitySprint", remap = false)
public abstract class ExtraSprintServerMixin {
   @Redirect(
      method = "getProcessedSprintStatus",
      at = @At(value = "INVOKE", target = "Lcom/tacz/guns/api/entity/ReloadState$StateType;isReloading()Z"),
      require = 0
   )
   private boolean overhaul$reloadSprint(StateType var1) {
      return !ExtraOptions.enabled("reloadWhileSprinting") && var1.isReloading();
   }
}
