package vn.taczdof.mixin;

import com.tacz.guns.api.item.IGun;
import com.tacz.guns.entity.shooter.ShooterDataHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vn.taczdof.ExtrasRev104;
import vn.taczdof.mag.ClipDrops;
import vn.taczdof.mag.CreativeAmmoRev10;
import vn.taczdof.mag.MagControls;
import vn.taczdof.mag.NativeMagazines;

@Mixin(targets = "com.tacz.guns.item.ModernKineticGunScriptAPI", remap = false)
public abstract class NativeMagazineReloadMixin {
   @Shadow
   private LivingEntity shooter;
   @Shadow
   private ItemStack itemStack;
   @Shadow
   private ShooterDataHolder dataHolder;
   @Unique
   private int overhaul$beforeFeed = -1;

   @Inject(method = "hasAmmoToConsume", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
   private void overhaul$magAvailable(CallbackInfoReturnable<Boolean> var1) {
      if (ExtrasRev104.magazine()) {
         Boolean var10000 = MagControls.reloadOverride(this.shooter, this.itemStack);
         if (var10000 != null) {
            var1.setReturnValue(var10000);
         } else {
            if (NativeMagazines.canReload(this.shooter, this.itemStack)) {
               var1.setReturnValue(true);
            }
         }
      }
   }

   @Inject(method = "consumeAmmoFromPlayer", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
   private void overhaul$nativeMagazine(int var1, CallbackInfoReturnable<Integer> var2) {
      if (ExtrasRev104.magazine()) {
         Integer var3 = NativeMagazines.feed(this.shooter, this.itemStack, this.dataHolder, var1);
         if (var3 != null) {
            var2.setReturnValue(var3);
         } else {
            if (CreativeAmmoRev10.creative(this.shooter)) {
               var2.setReturnValue(Math.max(var1, 0));
            }
         }
      }
   }

   @Inject(method = "putAmmoInMagazine", at = @At("HEAD"), require = 1, remap = false, cancellable = true)
   private void overhaul$beforePut(int var1, CallbackInfoReturnable<Integer> var2) {
      if (ExtrasRev104.magazine()) {
         Integer var10000 = MagControls.creativeFeed(this.shooter, this.itemStack, this.dataHolder, var1);
         if (var10000 != null) {
            var2.setReturnValue(var10000);
         } else {
            IGun var3 = IGun.getIGunOrNull(this.itemStack);
            this.overhaul$beforeFeed = var3 == null ? -1 : var3.getCurrentAmmoCount(this.itemStack);
         }
      }
   }

   @Inject(method = "putAmmoInMagazine", at = @At("RETURN"), require = 1, remap = false)
   private void overhaul$afterPut(int var1, CallbackInfoReturnable<Integer> var2) {
      if (ExtrasRev104.magazine()) {
         if (var1 > 0) {
            ClipDrops.afterFeed(this.shooter, this.itemStack, this.dataHolder, this.overhaul$beforeFeed, var1);
            NativeMagazines.emptyReloadCompleted(this.shooter, this.itemStack, this.dataHolder, this.overhaul$beforeFeed);
         }
      }
   }
}
