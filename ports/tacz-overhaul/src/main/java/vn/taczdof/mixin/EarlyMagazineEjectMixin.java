package vn.taczdof.mixin;

import com.tacz.guns.api.entity.ReloadState;
import com.tacz.guns.entity.shooter.ShooterDataHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vn.taczdof.mag.NativeMagazines;

@Mixin(targets = "com.tacz.guns.item.ModernKineticGunItem", remap = false)
public abstract class EarlyMagazineEjectMixin {
   @Inject(
      method = "tickReload(Lcom/tacz/guns/entity/shooter/ShooterDataHolder;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/LivingEntity;)Lcom/tacz/guns/api/entity/ReloadState;",
      at = @At("HEAD"),
      require = 1,
      remap = false
   )
   private void overhaul$earlyEject(ShooterDataHolder var1, ItemStack var2, LivingEntity var3, CallbackInfoReturnable<ReloadState> var4) {
      NativeMagazines.earlyEject(var3, var2, var1);
   }
}
