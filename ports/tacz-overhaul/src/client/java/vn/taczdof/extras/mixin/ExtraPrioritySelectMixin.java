package vn.taczdof.extras.mixin;

import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import vn.taczdof.extras.ActionQueue;

@Mixin(targets = "com.tacz.guns.client.input.FireSelectKey", remap = false)
public abstract class ExtraPrioritySelectMixin {
   @Redirect(
      method = "doFireSelectLogic",
      at = @At(value = "INVOKE", target = "Lcom/tacz/guns/api/client/gameplay/IClientPlayerGunOperator;fireSelect()V"),
      require = 0
   )
   private static void overhaul$priority(IClientPlayerGunOperator var0) {
      if (!ActionQueue.request(Minecraft.getInstance().player, "fireSelectInterruptsShooting")) {
         var0.fireSelect();
      }
   }
}
