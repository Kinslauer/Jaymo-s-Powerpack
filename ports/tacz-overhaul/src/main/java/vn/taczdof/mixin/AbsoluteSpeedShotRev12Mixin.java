package vn.taczdof.mixin;

import com.tacz.guns.resource.index.CommonGunIndex;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.persistentballistics.IronVolleyRev107;
import vn.taczdof.AbsoluteSpeedRev12;

@Mixin(targets = "com.tacz.guns.item.ModernKineticGunScriptAPI", remap = false)
public abstract class AbsoluteSpeedShotRev12Mixin {
   @Shadow(remap = false)
   public abstract CommonGunIndex getGunIndex();

   @Redirect(method = "shootOnce(Z)V", at = @At(value = "INVOKE", target = "Ljava/lang/Double;doubleValue()D", remap = false), require = 1, remap = false)
   private double overhaul12$shotFactor(Double var1) {
      return AbsoluteSpeedRev12.factorD(var1, this.getGunIndex().getBulletData());
   }

   @Inject(method = "shootOnce(Z)V", at = @At("HEAD"), require = 0, remap = false)
   private void overhaul107$beginVolley(CallbackInfo var1) {
      IronVolleyRev107.begin();
   }

   @Inject(method = "shootOnce(Z)V", at = @At("RETURN"), require = 0, remap = false)
   private void overhaul107$endVolley(CallbackInfo var1) {
      IronVolleyRev107.end();
   }
}
