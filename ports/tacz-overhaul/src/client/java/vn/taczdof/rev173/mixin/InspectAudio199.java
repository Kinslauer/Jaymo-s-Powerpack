package vn.taczdof.rev173.mixin;

import com.tacz.guns.client.resource.GunDisplayInstance;
import com.tacz.guns.client.sound.GunSoundInstance;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vn.taczdof.limb.InspectGuard199;

@Mixin(targets = "com.tacz.guns.client.sound.SoundPlayManager", remap = false, priority = 2200)
public abstract class InspectAudio199 {
   @Shadow(remap = false)
   private static GunSoundInstance tmpSoundInstance;

   @Inject(method = "playInspectSound", at = @At("HEAD"), remap = false, require = 0)
   private static void overhaul199$before(LivingEntity var0, GunDisplayInstance var1, boolean var2, CallbackInfo var3) {
      InspectGuard199.beforeInspectSound(var0);
   }

   @Inject(method = "playInspectSound", at = @At("RETURN"), remap = false, require = 0)
   private static void overhaul199$after(LivingEntity var0, GunDisplayInstance var1, boolean var2, CallbackInfo var3) {
      InspectGuard199.captureInspect(var0, tmpSoundInstance);
   }

   @Inject(method = {"playAnimationSound", "playClientSound"}, at = @At("RETURN"), remap = false, require = 0)
   private static void overhaul199$keyframe(CallbackInfoReturnable<GunSoundInstance> var0) {
      InspectGuard199.captureKeyframe((GunSoundInstance)var0.getReturnValue());
   }
}
