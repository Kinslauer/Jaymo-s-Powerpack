package vn.taczdof.extras.mixin;

import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vn.taczdof.extras.ExtraOptions;

@Mixin(targets = "com.tacz.guns.client.resource.GunDisplayInstance", remap = false)
public abstract class ExtraDefaultSoundsMixin {
   @Inject(method = "getSounds", at = @At("HEAD"), cancellable = true, require = 0)
   private void overhaul$defaultSound(String var1, CallbackInfoReturnable<Identifier> var2) {
      if (ExtraOptions.enabled("forceDefaultHitAndKillSounds") && ("head_hit".equals(var1) || "flesh_hit".equals(var1) || "kill".equals(var1))) {
         var2.setReturnValue(Identifier.fromNamespaceAndPath("tacz", var1));
      }
   }
}
