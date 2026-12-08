package vn.taczdof.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vn.taczdof.GameBalanceRev7;
import vn.taczdof.HeavyRangeRev86;

@Mixin(targets = "com.tacz.guns.resource.index.CommonGunIndex", remap = false)
public abstract class GameSpeedRev7Mixin {
   @Inject(
      method = "getInstance(Lcom/tacz/guns/resource/pojo/GunIndexPOJO;)Lcom/tacz/guns/resource/index/CommonGunIndex;",
      at = @At(value = "RETURN", remap = false),
      remap = false,
      require = 0
   )
   private static void overhaul$registerGameSpeed(CallbackInfoReturnable var0) {
      Object var10000 = var0.getReturnValue();
      GameBalanceRev7.registerIndex(var10000);
      HeavyRangeRev86.apply(var10000);
   }
}
