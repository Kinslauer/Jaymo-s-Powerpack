package vn.taczdof.extras.mixin;

import com.tacz.guns.entity.shooter.ShooterDataHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import vn.taczdof.extras.ExtraOptions;

@Mixin(targets = "com.tacz.guns.entity.shooter.LivingEntityShoot", remap = false)
public abstract class ExtraShootServerMixin {
   @Redirect(
      method = "shoot(Ljava/util/function/Supplier;Ljava/util/function/Supplier;JFZ)Lcom/tacz/guns/api/entity/ShootResult;",
      at = @At(value = "FIELD", target = "Lcom/tacz/guns/entity/shooter/ShooterDataHolder;sprintTimeS:F"),
      require = 0
   )
   private float overhaul$shootSprint(ShooterDataHolder var1) {
      return ExtraOptions.enabled("shootWhileSprinting") ? 0.0F : var1.sprintTimeS;
   }
}
