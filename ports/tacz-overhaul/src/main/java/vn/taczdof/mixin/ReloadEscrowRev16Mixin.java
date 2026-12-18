package vn.taczdof.mixin;

import com.tacz.guns.api.entity.ReloadState;
import com.tacz.guns.api.item.gun.AbstractGunItem;
import com.tacz.guns.entity.shooter.ShooterDataHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.taczdof.extras.ReloadBroadcast;
import vn.taczdof.mag.ReloadEscrowRev16;

@Mixin(targets = "com.tacz.guns.entity.shooter.LivingEntityReload", remap = false, priority = 2000)
public abstract class ReloadEscrowRev16Mixin {
   @Shadow(remap = false)
   @Final
   private LivingEntity shooter;

   @Redirect(
      method = "lambda$reload$0(Lcom/tacz/guns/api/item/gun/AbstractGunItem;Lnet/minecraft/world/item/ItemStack;Lcom/tacz/guns/resource/index/CommonGunIndex;)V",
      at = @At(
         value = "INVOKE",
         target = "Lcom/tacz/guns/api/item/gun/AbstractGunItem;startReload(Lcom/tacz/guns/entity/shooter/ShooterDataHolder;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/LivingEntity;)Z",
         remap = false
      ),
      remap = false,
      require = 1
   )
   private boolean overhaul16$start(AbstractGunItem var1, ShooterDataHolder var2, ItemStack var3, LivingEntity var4) {
      // the extras' reload sound for nearby players rides on this redirect: two redirects on one call can't both apply,
      // and this one (priority 2000) always won, so the extras' own redirect was skipped at every start
      boolean empty = ReloadBroadcast.empty(var1, var3);
      boolean started = ReloadEscrowRev16.start(var1, var2, var3, var4);
      if (started) {
         ReloadBroadcast.started(var1, var3, var4, empty);
      }

      return started;
   }

   @Redirect(
      method = "tickReloadState()Lcom/tacz/guns/api/entity/ReloadState;",
      at = @At(
         value = "INVOKE",
         target = "Lcom/tacz/guns/api/item/gun/AbstractGunItem;tickReload(Lcom/tacz/guns/entity/shooter/ShooterDataHolder;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/LivingEntity;)Lcom/tacz/guns/api/entity/ReloadState;",
         remap = false
      ),
      remap = false,
      require = 1
   )
   private ReloadState overhaul16$tick(AbstractGunItem var1, ShooterDataHolder var2, ItemStack var3, LivingEntity var4) {
      return ReloadEscrowRev16.tick(var1, var2, var3, var4);
   }

   @Inject(method = "cancelReload()V", at = @At(value = "HEAD", remap = false), remap = false, cancellable = true, require = 1)
   private void overhaul16$cancel(CallbackInfo var1) {
      if (ReloadEscrowRev16.keepReload(this.shooter)) {
         var1.cancel();
      } else {
         ReloadEscrowRev16.cancel(this.shooter);
      }
   }

   @Inject(method = "reload()V", at = @At(value = "HEAD", remap = false), remap = false, cancellable = true, require = 1)
   private void overhaul21$busy(CallbackInfo var1) {
      if (ReloadEscrowRev16.busy(this.shooter)) {
         var1.cancel();
      }
   }
}
