package vn.taczdof.mixin;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import vn.taczdof.mag.MagControlClient;

/** TaCZ's reload request: sent as "reload with this magazine" when one was picked. */
@Mixin(targets = "com.tacz.guns.client.gameplay.LocalPlayerReload", remap = false)
public abstract class MagControlSendMixin {
   @Redirect(
      method = "lambda$reload$0",
      at = @At(
         value = "INVOKE",
         target = "Lnet/fabricmc/fabric/api/client/networking/v1/ClientPlayNetworking;send(Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload;)V"
      ),
      require = 1,
      remap = false
   )
   private void overhaul$sendSelected(CustomPacketPayload payload) {
      MagControlClient.sendReload(payload);
   }
}
