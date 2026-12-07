package vn.taczdof.mixin;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import vn.taczdof.FreeAimShotRev18;

/** Just before TaCZ sends a shot, the free aim goes ahead of it (FreeAimShotRev18). */
@Mixin(targets = "com.tacz.guns.client.gameplay.LocalPlayerShoot", remap = false)
public abstract class FreeAimSendRev18Mixin {
   @Shadow(remap = false)
   @Final
   private LocalPlayer player;

   @Redirect(
      method = "lambda$doShoot$0",
      at = @At(value = "INVOKE", target = "Lnet/fabricmc/fabric/api/client/networking/v1/ClientPlayNetworking;send(Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload;)V"),
      require = 1
   )
   private void overhaul18$send(CustomPacketPayload var2) {
      ClientPlayNetworking.send(FreeAimShotRev18.attach(this.player));
      ClientPlayNetworking.send(var2);
   }
}
