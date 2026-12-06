package vn.taczdof.mixin;

import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.taczdof.GroundCasings;

@Mixin(targets = "com.tacz.guns.client.model.functional.ShellRender", remap = false)
public abstract class NativeShellSuppressMixin {
   @Inject(method = "addShell(Lorg/joml/Vector3f;)V", at = @At("HEAD"), cancellable = true, remap = false, require = 1)
   private void overhaul$noFlyingShell(Vector3f var1, CallbackInfo var2) {
      if (GroundCasings.canReplace()) {
         var2.cancel();
      }
   }
}
