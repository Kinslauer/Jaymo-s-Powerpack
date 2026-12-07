package vn.taczdof.rev173.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.taczdof.limb.GunJamClientRev173;

@Mixin(targets = "com.tacz.guns.api.client.animation.ObjectAnimationRunner", remap = false)
public abstract class InspectEnd181 {
   @Inject(
      method = "updateProgress",
      at = {
            @At(value = "INVOKE", target = "Lcom/tacz/guns/api/client/animation/ObjectAnimationRunner;stop()V"),
            @At(value = "INVOKE", target = "Lcom/tacz/guns/api/client/animation/ObjectAnimationRunner;hold()V")
      },
      cancellable = false,
      remap = false
   )
   private void complete(long var1, CallbackInfo var3) {
      GunJamClientRev173.naturalEnd(this);
   }
}
