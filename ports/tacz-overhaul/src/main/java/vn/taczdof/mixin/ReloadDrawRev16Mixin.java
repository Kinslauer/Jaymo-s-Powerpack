package vn.taczdof.mixin;

import java.util.function.Supplier;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.taczdof.mag.ReloadEscrowRev16;

@Mixin(targets = "com.tacz.guns.entity.shooter.LivingEntityDrawGun", remap = false, priority = 2000)
public abstract class ReloadDrawRev16Mixin {
   @Shadow(remap = false)
   @Final
   private LivingEntity shooter;

   @Inject(method = "draw(Ljava/util/function/Supplier;)V", at = @At(value = "HEAD", remap = false), remap = false, cancellable = true, require = 1)
   private void overhaul16$cancel(Supplier var1, CallbackInfo var2) {
      if (ReloadEscrowRev16.keepDraw(this.shooter, var1)) {
         var2.cancel();
      } else {
         ReloadEscrowRev16.cancel(this.shooter);
      }
   }
}
