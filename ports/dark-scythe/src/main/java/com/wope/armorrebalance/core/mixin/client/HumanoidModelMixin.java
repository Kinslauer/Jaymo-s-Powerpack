package com.wope.armorrebalance.core.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wope.armorrebalance.core.client.Bend;
import com.wope.armorrebalance.core.client.Poser;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HumanoidModel.class)
abstract class HumanoidModelMixin {
   @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("HEAD"))
   private void darkscythe$straight(HumanoidRenderState state, CallbackInfo ci) {
      Poser.straighten((HumanoidModel<?>)(Object)this);
   }

   @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
   private void darkscythe$poses(HumanoidRenderState state, CallbackInfo ci) {
      Poser.pose(state, (HumanoidModel<?>)(Object)this);
   }

   @Inject(method = "translateToHand(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;)V", at = @At("TAIL"))
   private void darkscythe$hand(HumanoidRenderState state, HumanoidArm arm, PoseStack pose, CallbackInfo ci) {
      HumanoidModel<?> m = (HumanoidModel<?>)(Object)this;
      Bend.hand(pose, arm == HumanoidArm.LEFT ? m.leftArm : m.rightArm);
   }
}
