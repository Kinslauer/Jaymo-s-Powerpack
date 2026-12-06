package vn.taczdof.rev173.mixin;

import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.taczdof.limb.GunJamRev173;

@Mixin(targets = "com.tacz.guns.client.gameplay.LocalPlayerReload", remap = false, priority = 2100)
public abstract class ClientReloadMixin {
   @Shadow(remap = false)
   @Final
   private LocalPlayer player;

   @Inject(method = "reload()V", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
   private void overhaul173$jam(CallbackInfo var1) {
      if (this.player != null && GunJamRev173.jammed(this.player.getMainHandItem())) {
         var1.cancel();
      }
   }
}
