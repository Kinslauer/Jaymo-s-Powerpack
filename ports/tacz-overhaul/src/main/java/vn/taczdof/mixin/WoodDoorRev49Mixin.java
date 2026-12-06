package vn.taczdof.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.taczdof.WoodDoorRev49;

@Mixin(targets = "com.tacz.guns.entity.shooter.LivingEntityMelee", remap = false)
public abstract class WoodDoorRev49Mixin {
   @Inject(
      method = "scheduleTickMelee",
      at = @At(
         value = "INVOKE",
         target = "Lcom/tacz/guns/api/item/gun/AbstractGunItem;melee(Lcom/tacz/guns/entity/shooter/ShooterDataHolder;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;)V"
      ),
      remap = false,
      require = 0
   )
   private void overhaul$woodDoorRev49(CallbackInfo var1) {
      WoodDoorRev49.impact(this);
   }
}
