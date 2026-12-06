package vn.taczdof.extras.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.taczdof.extras.ExtraOptions;

@Mixin(targets = "com.tacz.guns.client.event.RenderCrosshairEvent", remap = false)
public abstract class ExtraHitMarkerMixin {
   @Inject(method = "renderHitMarker", at = @At("HEAD"), cancellable = true, require = 0)
   private static void overhaul$hide(CallbackInfo var0) {
      if (ExtraOptions.enabled("hideHitMarkers")) {
         var0.cancel();
      }
   }
}
