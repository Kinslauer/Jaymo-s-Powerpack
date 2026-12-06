package vn.taczdof.mixin;

import com.tacz.guns.api.entity.ReloadState;
import com.tacz.guns.entity.shooter.ShooterDataHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vn.taczdof.mag.ClipReload;

@Mixin(targets = "com.tacz.guns.item.ModernKineticGunItem", remap = false)
public abstract class ClipReloadMixin {
   @Inject(method = "startReload", at = @At("HEAD"), cancellable = true, remap = false, require = 1)
   private void overhaul$clipStart(ShooterDataHolder var1, ItemStack var2, LivingEntity var3, CallbackInfoReturnable<Boolean> var4) {
      Boolean var5 = ClipReload.start(var1, var2, var3);
      if (var5 != null) {
         var4.setReturnValue(var5);
      }
   }

   @Inject(method = "tickReload", at = @At("HEAD"), cancellable = true, remap = false, require = 1)
   private void overhaul$clipTick(ShooterDataHolder var1, ItemStack var2, LivingEntity var3, CallbackInfoReturnable<ReloadState> var4) {
      ReloadState var5 = ClipReload.tick(var1, var2, var3);
      if (var5 != null) {
         var4.setReturnValue(var5);
      }
   }

   @Inject(method = "interruptReload", at = @At("HEAD"), cancellable = true, remap = false, require = 1)
   private void overhaul$clipInterrupt(ShooterDataHolder var1, ItemStack var2, LivingEntity var3, CallbackInfo var4) {
      if (ClipReload.interrupt(var1, var2)) {
         var4.cancel();
      }
   }
}
