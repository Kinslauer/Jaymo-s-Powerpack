package com.wope.armorrebalance.core.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wope.armorrebalance.core.client.Poser;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AvatarRenderer.class)
abstract class AvatarRendererMixin {
   @Inject(method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V", at = @At("TAIL"))
   private void darkscythe$leans(AvatarRenderState state, PoseStack pose, float yaw, float scale, CallbackInfo ci) {
      Poser.lean(state, pose);
   }
}
