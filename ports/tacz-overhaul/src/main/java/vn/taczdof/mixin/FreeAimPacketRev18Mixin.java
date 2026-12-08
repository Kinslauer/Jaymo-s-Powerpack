package vn.taczdof.mixin;

import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ShootResult;
import com.tacz.guns.network.message.ClientMessagePlayerShoot;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import vn.taczdof.FreeAimShotRev18;

/** A shot goes where the gun points with free aim (the aim sent just before it: FreeAimShotRev18), not the view's centre. */
@Mixin(value = ClientMessagePlayerShoot.class, remap = false)
public abstract class FreeAimPacketRev18Mixin {
   @Redirect(
      method = "lambda$handle$0",
      at = @At(value = "INVOKE", target = "Lcom/tacz/guns/api/entity/IGunOperator;shoot(Ljava/util/function/Supplier;Ljava/util/function/Supplier;JF)Lcom/tacz/guns/api/entity/ShootResult;"),
      require = 1
   )
   private static ShootResult overhaul18$direction(
      IGunOperator var0, Supplier<Float> var1, Supplier<Float> var2, long var3, float var5, ServerPlayNetworking.Context var6, ClientMessagePlayerShoot var7
   ) {
      return FreeAimShotRev18.shoot(var0, var1, var2, var3, var5, var6.player());
   }
}
