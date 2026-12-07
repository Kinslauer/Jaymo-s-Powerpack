package vn.taczdof.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.taczdof.mag.MagControls;

@Mixin(targets = "com.tacz.guns.entity.shooter.LivingEntityReload", remap = false)
public abstract class MagControlServerMixin {
   @Shadow
   private LivingEntity shooter;

   @Inject(method = "reload()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
   private void overhaul$blockAbsent(CallbackInfo var1) {
      if (MagControls.blockReload(this.shooter)) {
         var1.cancel();
      }
   }
}
