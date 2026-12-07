package vn.taczdof.extras.mixin;

import com.tacz.guns.client.gameplay.LocalPlayerBolt;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import vn.taczdof.extras.ExtraOptions;

@Mixin(targets = "com.tacz.guns.client.gameplay.LocalPlayerBolt", remap = false)
public abstract class ExtraBoltMixin {
   @Redirect(method = "tickAutoBolt", at = @At(value = "INVOKE", target = "Lcom/tacz/guns/client/gameplay/LocalPlayerBolt;bolt()V"), require = 0)
   private void overhaul$manual(LocalPlayerBolt var1) {
      if (!ExtraOptions.enabled("manualBolting")) {
         var1.bolt();
      }
   }
}
