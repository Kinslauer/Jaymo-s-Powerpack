package vn.taczdof.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vn.taczdof.DualOpticRev157;

@Mixin(targets = "com.tacz.guns.client.input.ZoomKey", remap = false)
public abstract class EyeReliefKeyRev114Mixin {
   @Inject(method = "onZoomPress()Z", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
   private static void overhaul$eyeReliefKey(CallbackInfoReturnable<Boolean> var0) {
      if (DualOpticRev157.toggle()) {
         var0.setReturnValue(true);
      }
   }

   @Inject(method = "onZoomPress()V", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
   private static void overhaul$eyeReliefLegacyKey(CallbackInfo var0) {
      if (DualOpticRev157.toggle()) {
         var0.cancel();
      }
   }
}
