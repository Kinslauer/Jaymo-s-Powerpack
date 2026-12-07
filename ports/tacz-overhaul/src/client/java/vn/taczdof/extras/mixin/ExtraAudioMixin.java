package vn.taczdof.extras.mixin;

import com.tacz.guns.client.resource.GunDisplayInstance;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.taczdof.extras.ExtraOptions;

@Mixin(targets = "com.tacz.guns.client.sound.SoundPlayManager", remap = false)
public abstract class ExtraAudioMixin {
   @Inject(method = "playHeadHitSound", at = @At("HEAD"), cancellable = true, require = 0)
   private static void overhaul$playHeadHitSound(CallbackInfo var0) {
      if (ExtraOptions.enabled("suppressHeadshotSounds")) {
         var0.cancel();
      }
   }

   @Inject(method = "playFleshHitSound", at = @At("HEAD"), cancellable = true, require = 0)
   private static void overhaul$playFleshHitSound(CallbackInfo var0) {
      if (ExtraOptions.enabled("suppressHitSounds")) {
         var0.cancel();
      }
   }

   @Inject(method = "playKillSound", at = @At("HEAD"), cancellable = true, require = 0)
   private static void overhaul$playKillSound(CallbackInfo var0) {
      if (ExtraOptions.enabled("suppressKillSounds")) {
         var0.cancel();
      }
   }

   @Redirect(
      method = "lambda$playMessageSound$0",
      at = @At(
         value = "INVOKE",
         target = "Lcom/tacz/guns/client/resource/GunDisplayInstance;getSounds(Ljava/lang/String;)Lnet/minecraft/resources/Identifier;"
      ),
      require = 0
   )
   private static Identifier overhaul$firstPerson(GunDisplayInstance var0, String var1) {
      if (ExtraOptions.enabled("forceFirstPersonShootingSound")) {
         String var2 = "shoot_3p".equals(var1) ? "shoot" : ("silence_3p".equals(var1) ? "silence" : null);
         if (var2 != null) {
            Identifier var3 = var0.getSounds(var2);
            if (var3 != null) {
               return var3;
            }
         }
      }

      return var0.getSounds(var1);
   }
}
