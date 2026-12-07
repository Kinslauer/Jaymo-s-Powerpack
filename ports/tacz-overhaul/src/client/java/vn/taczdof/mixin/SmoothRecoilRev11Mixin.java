package vn.taczdof.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import vn.taczdof.RecoilRev11;

@Mixin(targets = "com.tacz.guns.resource.pojo.data.gun.GunRecoil", remap = false)
public abstract class SmoothRecoilRev11Mixin {
   @ModifyVariable(
      method = "genPitchSplineFunction(F)Lorg/apache/commons/math3/analysis/polynomials/PolynomialSplineFunction;",
      at = @At(value = "HEAD", remap = false),
      argsOnly = true,
      ordinal = 0,
      require = 1,
      remap = false
   )
   private float overhaul11$Pitch(float var1) {
      return RecoilRev11.pitch(var1);
   }

   @ModifyVariable(
      method = "genYawSplineFunction(F)Lorg/apache/commons/math3/analysis/polynomials/PolynomialSplineFunction;",
      at = @At(value = "HEAD", remap = false),
      argsOnly = true,
      ordinal = 0,
      require = 1,
      remap = false
   )
   private float overhaul11$Yaw(float var1) {
      return RecoilRev11.yaw(var1);
   }
}
