package vn.taczdof.mixin;

import com.tacz.guns.api.entity.ShootResult;
import com.tacz.guns.entity.shooter.ShooterDataHolder;
import java.util.function.Supplier;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vn.taczdof.mag.ReloadEscrowRev16;

@Mixin(targets = "com.tacz.guns.entity.shooter.LivingEntityShoot", remap = false, priority = 2000)
public abstract class ReloadShootRev16Mixin {
   @Shadow(remap = false)
   @Final
   private LivingEntity shooter;
   @Shadow(remap = false)
   @Final
   private ShooterDataHolder data;

   @Inject(
      method = "shoot(Ljava/util/function/Supplier;Ljava/util/function/Supplier;J)Lcom/tacz/guns/api/entity/ShootResult;",
      at = @At(value = "HEAD", remap = false),
      remap = false,
      cancellable = true,
      require = 1
   )
   private void overhaul16$shoot1(Supplier var1, Supplier var2, long var3, CallbackInfoReturnable var5) {
      if (ReloadEscrowRev16.shootLocked(this.shooter, this.data)) {
         var5.setReturnValue(ShootResult.IS_RELOADING);
      }
   }

   @Inject(
      method = "shoot(Ljava/util/function/Supplier;Ljava/util/function/Supplier;JF)Lcom/tacz/guns/api/entity/ShootResult;",
      at = @At(value = "HEAD", remap = false),
      remap = false,
      cancellable = true,
      require = 1
   )
   private void overhaul16$shoot2(Supplier var1, Supplier var2, long var3, float var5, CallbackInfoReturnable var6) {
      if (ReloadEscrowRev16.shootLocked(this.shooter, this.data)) {
         var6.setReturnValue(ShootResult.IS_RELOADING);
      }
   }

   @Inject(
      method = "shoot(Ljava/util/function/Supplier;Ljava/util/function/Supplier;JFZ)Lcom/tacz/guns/api/entity/ShootResult;",
      at = @At(value = "HEAD", remap = false),
      remap = false,
      cancellable = true,
      require = 1
   )
   private void overhaul16$shoot3(Supplier var1, Supplier var2, long var3, float var5, boolean var6, CallbackInfoReturnable var7) {
      if (ReloadEscrowRev16.shootLocked(this.shooter, this.data)) {
         var7.setReturnValue(ShootResult.IS_RELOADING);
      }
   }
}
