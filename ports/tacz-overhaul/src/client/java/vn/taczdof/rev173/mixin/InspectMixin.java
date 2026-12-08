package vn.taczdof.rev173.mixin;

import cn.sh1rocu.tacz.api.event.InputEvent;
import com.tacz.guns.client.input.InspectKey;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.taczdof.limb.GunJamClientRev173;

/** The inspect key on a jammed gun clears the jam (an unjam animation) instead of inspecting. */
@Mixin(targets = "com.tacz.guns.client.input.InspectKey", remap = false, priority = 2100)
public abstract class InspectMixin {
   @Inject(method = "onInspectPress", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
   private static void overhaul173$unjam(InputEvent.Key event, CallbackInfo ci) {
      if (event.getAction() == 1 && InspectKey.INSPECT_KEY.matches(event.asMinecraftEvent()) && GunJamClientRev173.inspect()) {
         ci.cancel();
      }
   }
}
