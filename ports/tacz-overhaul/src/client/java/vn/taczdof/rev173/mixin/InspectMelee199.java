package vn.taczdof.rev173.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.taczdof.limb.InspectGuard199;

@Mixin(targets = "com.tacz.guns.client.gameplay.LocalPlayerMelee", remap = false, priority = 2200)
public abstract class InspectMelee199 {
   @Inject(method = "melee()V", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
   private void overhaul199$lock(CallbackInfo var1) {
      if (InspectGuard199.locked()) {
         var1.cancel();
      }
   }
}
