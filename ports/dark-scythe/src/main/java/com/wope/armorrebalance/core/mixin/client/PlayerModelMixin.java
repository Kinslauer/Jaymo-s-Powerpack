package com.wope.armorrebalance.core.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wope.armorrebalance.core.client.Bend;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerModel.class)
abstract class PlayerModelMixin {
   @Inject(method = "translateToHand(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;)V", at = @At("TAIL"))
   private void darkscythe$hand(AvatarRenderState state, HumanoidArm arm, PoseStack pose, CallbackInfo ci) {
      PlayerModel m = (PlayerModel)(Object)this;
      Bend.hand(pose, arm == HumanoidArm.LEFT ? m.leftArm : m.rightArm);
   }
}
