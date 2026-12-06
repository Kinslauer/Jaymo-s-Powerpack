package vn.taczdof.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.persistentballistics.IronVolleyRev107;

@Mixin(targets = "com.tacz.guns.entity.EntityKineticBullet", remap = false)
public abstract class IronVolleyBulletRev107Mixin {
   @Inject(method = "<init>*", at = @At("RETURN"), require = 0, remap = false)
   private void overhaul107$attachVolley(CallbackInfo var1) {
      IronVolleyRev107.attach(this);
   }
}
