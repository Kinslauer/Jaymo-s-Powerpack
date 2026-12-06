package vn.taczdof.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.tacz.guns.client.model.BedrockGunModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.taczdof.EyeReliefRev114;

@Mixin(targets = "com.tacz.guns.client.event.FirstPersonRenderGunEvent", remap = false)
public abstract class EyeReliefRenderRev114Mixin {
   @Inject(
      method = "applyFirstPersonGunTransform(Lnet/minecraft/client/player/LocalPlayer;Lnet/minecraft/world/item/ItemStack;Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/tacz/guns/client/model/BedrockGunModel;F)V",
      at = @At("HEAD"),
      require = 0,
      remap = false
   )
   private static void overhaul$eyeReliefRender(LocalPlayer var0, ItemStack var1, PoseStack var2, BedrockGunModel var3, float var4, CallbackInfo var5) {
      EyeReliefRev114.apply(var0, var1, var2, var4);
   }
}
