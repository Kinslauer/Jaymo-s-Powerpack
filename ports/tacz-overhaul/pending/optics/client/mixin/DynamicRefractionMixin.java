package vn.taczdof.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vn.taczdof.DynamicShaderCompat;

@Pseudo
@Mixin(targets = "net.irisshaders.iris.shaderpack.programs.ProgramSource", remap = false)
public abstract class DynamicRefractionMixin {
   @Inject(method = "getFragmentSource()Ljava/util/Optional;", at = @At("RETURN"), cancellable = true, require = 0, remap = false)
   private void tacz$guardRefraction(CallbackInfoReturnable var1) {
      DynamicShaderCompat.guardRefractionCallback(this, var1);
   }
}
