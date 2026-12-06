package vn.taczdof.mixin;

import net.minecraftforge.client.event.ViewportEvent.ComputeFov;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.taczdof.EyeReliefRev114;

@Mixin(targets = "com.tacz.guns.client.event.CameraSetupEvent", remap = false)
public abstract class EyeReliefFovRev114Mixin {
   @Inject(
      method = "applyScopeMagnification(Lnet/minecraftforge/client/event/ViewportEvent$ComputeFov;)V",
      at = @At("HEAD"),
      cancellable = true,
      require = 0,
      remap = false
   )
   private static void overhaul$disableNativeWorldZoom(ComputeFov var0, CallbackInfo var1) {
      if (EyeReliefRev114.suppressWorldFov(var0)) {
         var1.cancel();
      }
   }
}
