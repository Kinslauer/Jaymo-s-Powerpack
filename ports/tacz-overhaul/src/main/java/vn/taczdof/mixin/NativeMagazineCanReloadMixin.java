package vn.taczdof.mixin;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vn.taczdof.mag.MagControls;
import vn.taczdof.mag.NativeMagazines;

@Mixin(targets = "com.tacz.guns.api.item.gun.AbstractGunItem", remap = false)
public abstract class NativeMagazineCanReloadMixin {
   @Inject(method = "canReload", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
   private void overhaul$magReload(LivingEntity var1, ItemStack var2, CallbackInfoReturnable<Boolean> var3) {
      Boolean var10000 = MagControls.reloadOverride(var1, var2);
      if (var10000 != null) {
         var3.setReturnValue(var10000);
      } else {
         if (NativeMagazines.canReload(var1, var2)) {
            var3.setReturnValue(true);
         }
      }
   }
}
