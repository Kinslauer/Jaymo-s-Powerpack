package vn.taczdof.rev173.mixin;

import com.tacz.guns.api.entity.ShootResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vn.taczdof.limb.InspectGuard199;

@Mixin(targets = "com.tacz.guns.client.gameplay.LocalPlayerShoot", remap = false, priority = 2200)
public abstract class InspectShoot199 {
   @Inject(method = "shoot()Lcom/tacz/guns/api/entity/ShootResult;", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
   private void overhaul199$shoot(CallbackInfoReturnable<ShootResult> var1) {
      if (InspectGuard199.shoot()) {
         var1.setReturnValue(ShootResult.COOL_DOWN);
      }
   }

   @Inject(method = "chargeShoot(Z)Z", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
   private void overhaul199$charge(boolean var1, CallbackInfoReturnable<Boolean> var2) {
      if (InspectGuard199.locked()) {
         var2.setReturnValue(false);
      }
   }
}
