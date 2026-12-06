package vn.taczdof.rev173.mixin;

import com.tacz.guns.api.client.animation.ObjectAnimation.PlayType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.taczdof.limb.GunJamClientRev173;
import vn.taczdof.limb.InspectGuard199;
import vn.taczdof.limb.MagCheckClient;

@Mixin(targets = "com.tacz.guns.api.client.animation.AnimationController", remap = false)
public abstract class InspectPlay181 {
   @Inject(method = "run", at = @At("RETURN"), cancellable = false, remap = false)
   private void observe(int var1, String var2, PlayType var3, float var4, CallbackInfo var5) {
      MagCheckClient.observe(this, var1, var2);
      GunJamClientRev173.played(this, var1, var2);
      InspectGuard199.observe(this, var1, var2);
   }

   @ModifyVariable(
      method = "run(ILjava/lang/String;Lcom/tacz/guns/api/client/animation/ObjectAnimation$PlayType;F)V",
      at = @At("HEAD"),
      argsOnly = true,
      ordinal = 0,
      remap = false,
      require = 0
   )
   private String overhaul192$nativeClip(String var1) {
      return GunJamClientRev173.selectClip192(this, var1);
   }
}
