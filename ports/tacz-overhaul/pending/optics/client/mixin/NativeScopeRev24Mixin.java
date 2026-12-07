package vn.taczdof.mixin;

import com.tacz.guns.client.resource.pojo.display.attachment.ScopeLensConfig;
import java.util.function.Consumer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vn.taczdof.LensTimingRev48;
import vn.taczdof.NativeLensPip;

@Mixin(targets = "com.tacz.guns.client.renderer.scope.ScopeLensRenderer", remap = false)
public abstract class NativeScopeRev24Mixin {
   @Inject(
      method = "capture(FFFILcom/tacz/guns/client/resource/pojo/display/attachment/ScopeLensConfig;Ljava/util/function/Consumer;Ljava/util/function/Consumer;)Z",
      at = @At("HEAD"),
      cancellable = true,
      remap = false,
      require = 0
   )
   private static void overhaul$oneLens(
      float var0, float var1, float var2, int var3, ScopeLensConfig var4, Consumer var5, Consumer var6, CallbackInfoReturnable var7
   ) {
      if (NativeLensPip.didDrawRev24()) {
         var7.setReturnValue(Boolean.FALSE);
      }
   }

   @ModifyConstant(method = "registerShader", constant = @Constant(stringValue = "scope_lens"), remap = false, require = 0)
   private static String overhaul$shaderRev48(String var0) {
      return "scope_lens_overhaul48";
   }

   @Inject(method = "drawLens", at = @At("HEAD"), require = 0, remap = false)
   private static void overhaul$thermalUniformRev48(CallbackInfo var0) {
      LensTimingRev48.nativeUniform();
   }
}
