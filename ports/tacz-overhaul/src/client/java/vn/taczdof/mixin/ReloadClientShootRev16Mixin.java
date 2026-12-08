package vn.taczdof.mixin;

import com.tacz.guns.api.entity.ShootResult;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vn.taczdof.mag.ClientReloadLockRev16;

@Mixin(targets = "com.tacz.guns.client.gameplay.LocalPlayerShoot", remap = false, priority = 2000)
/** No shot goes off while a reload is running, by its synced state or its animation (ClientReloadLockRev16). */
public abstract class ReloadClientShootRev16Mixin {
   @Shadow(remap = false)
   @Final
   private LocalPlayer player;

   @Inject(method = "shoot()Lcom/tacz/guns/api/entity/ShootResult;", at = @At(value = "HEAD", remap = false), remap = false, cancellable = true, require = 1)
   private void overhaul16$shoot(CallbackInfoReturnable<ShootResult> var1) {
      if (ClientReloadLockRev16.locked(this.player)) {
         var1.setReturnValue(ShootResult.IS_RELOADING);
      }
   }

   @Inject(method = "chargeShoot(Z)Z", at = @At(value = "HEAD", remap = false), remap = false, cancellable = true, require = 1)
   private void overhaul16$charge(boolean var1, CallbackInfoReturnable<Boolean> var2) {
      if (ClientReloadLockRev16.locked(this.player)) {
         var2.setReturnValue(Boolean.FALSE);
      }
   }
}
