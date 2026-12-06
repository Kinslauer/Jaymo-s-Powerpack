package vn.taczdof.mixin;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.taczdof.mag.MagControlClient;

/** While the magazine picker shows, the mouse wheel moves its cursor instead of the hotbar. */
@Mixin(MouseHandler.class)
public abstract class MagScrollMixin {
   @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
   private void overhaul$pickMagazine(long handle, double xoffset, double yoffset, CallbackInfo ci) {
      if (MagControlClient.scroll(yoffset)) {
         ci.cancel();
      }
   }
}
