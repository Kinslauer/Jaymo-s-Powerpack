package vn.taczdof.rev173.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.taczdof.limb.GunJamRev173;

@Mixin(targets = "com.tacz.guns.entity.shooter.LivingEntityReload", remap = false, priority = 2100)
public abstract class ServerReloadMixin {
   @Shadow(remap = false)
   @Final
   private LivingEntity shooter;

   @Inject(method = "reload()V", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
   private void overhaul173$jam(CallbackInfo var1) {
      if (this.shooter != null && GunJamRev173.jammed(this.shooter.getMainHandItem())) {
         var1.cancel();
      }
   }
}
