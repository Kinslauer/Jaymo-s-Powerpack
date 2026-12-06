package vn.taczdof.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vn.taczdof.Gameplay155;

@Mixin(targets = "com.tacz.guns.resource.pojo.data.gun.GunData", remap = false)
public abstract class GameplayProfileMixin {
   @Inject(method = "getBulletData()Lcom/tacz/guns/resource/pojo/data/gun/BulletData;", remap = false, require = 0, at = @At("RETURN"))
   private void overhaul155$tune(CallbackInfoReturnable var1) {
      Gameplay155.tune(this, var1.getReturnValue());
   }
}
