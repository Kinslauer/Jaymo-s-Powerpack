package vn.taczdof.mixin;

import cn.sh1rocu.tacz.api.event.InputEvent;
import cn.sh1rocu.tacz.api.event.PlayerTickEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.taczdof.mag.MagControlClient;

/** Holds TaCZ's reload back while the magazine picker decides which magazine goes in (MagControlClient). */
@Mixin(targets = "com.tacz.guns.client.input.ReloadKey", remap = false)
public abstract class MagControlKeyMixin {
   @Inject(method = "onReloadPress", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
   private static void overhaul$hold(InputEvent.Key event, CallbackInfo ci) {
      if (MagControlClient.reloadPressed(event.getKey(), event.getScanCode(), event.getAction(), event.getModifiers())) {
         ci.cancel();
      }
   }

   @Inject(method = "autoReload", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
   private static void overhaul$waitForPicker(PlayerTickEvent.Pre event, CallbackInfo ci) {
      if (MagControlClient.choosing()) {
         ci.cancel();
      }
   }
}
