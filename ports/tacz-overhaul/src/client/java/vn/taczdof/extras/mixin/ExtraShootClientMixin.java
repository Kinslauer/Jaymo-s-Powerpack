package vn.taczdof.extras.mixin;

import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ShootResult;
import com.tacz.guns.client.gameplay.LocalPlayerDataHolder;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vn.taczdof.extras.ActionQueue;
import vn.taczdof.extras.ExtraOptions;

@Mixin(targets = "com.tacz.guns.client.gameplay.LocalPlayerShoot", remap = false)
public abstract class ExtraShootClientMixin {
   @Shadow
   @Final
   private LocalPlayerDataHolder data;

   @Redirect(
      method = "shoot()Lcom/tacz/guns/api/entity/ShootResult;",
      at = @At(value = "INVOKE", target = "Lcom/tacz/guns/api/entity/IGunOperator;getSynSprintTime()F"),
      require = 0
   )
   private float overhaul$shootSprint(IGunOperator var1) {
      return ExtraOptions.enabled("shootWhileSprinting") ? 0.0F : var1.getSynSprintTime();
   }

   @Inject(method = "shoot()Lcom/tacz/guns/api/entity/ShootResult;", at = @At("HEAD"), cancellable = true, require = 0)
   private void overhaul$holdShot(CallbackInfoReturnable<ShootResult> var1) {
      if (ActionQueue.pending(this.data)) {
         var1.setReturnValue(ShootResult.COOL_DOWN);
      }
   }

   @Inject(method = "chargeShoot", at = @At("HEAD"), cancellable = true, require = 0)
   private void overhaul$holdCharge(CallbackInfoReturnable<Boolean> var1) {
      if (ActionQueue.pending(this.data)) {
         var1.setReturnValue(false);
      }
   }

   @Inject(method = "preCheck", at = @At("HEAD"), cancellable = true, require = 0)
   private void overhaul$waitBolt(CallbackInfoReturnable<ShootResult> var1) {
      if (ExtraOptions.enabled("manualBolting") && this.data.isBolting) {
         var1.setReturnValue(ShootResult.IS_BOLTING);
      }
   }
}
