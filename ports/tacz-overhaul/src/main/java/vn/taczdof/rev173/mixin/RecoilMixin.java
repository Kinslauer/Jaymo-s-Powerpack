package vn.taczdof.rev173.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vn.taczdof.limb.RecoilConditionRev173;

@Mixin(targets = "com.tacz.guns.api.modifier.ParameterizedCache", remap = false)
public abstract class RecoilMixin {
   @Inject(method = "eval(D)D", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
   private void overhaul173$wear(double var1, CallbackInfoReturnable<Double> var3) {
      double var4 = (Double)var3.getReturnValue();
      double var6 = RecoilConditionRev173.scale(this, var4);
      if (var6 != var4) {
         var3.setReturnValue(var6);
      }
   }

   @Inject(method = "eval(DDDD)D", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
   private void overhaul173$wearExtra(double var1, double var3, double var5, double var7, CallbackInfoReturnable<Double> var9) {
      double var10 = (Double)var9.getReturnValue();
      double var12 = RecoilConditionRev173.scale(this, var10);
      if (var12 != var10) {
         var9.setReturnValue(var12);
      }
   }
}
