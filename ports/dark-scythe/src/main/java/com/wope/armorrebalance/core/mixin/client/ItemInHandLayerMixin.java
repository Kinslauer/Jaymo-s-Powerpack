package com.wope.armorrebalance.core.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wope.armorrebalance.core.client.Poser;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandLayer.class)
abstract class ItemInHandLayerMixin {
   @Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
   private void darkscythe$weapon(
      ArmedEntityRenderState state, ItemStackRenderState item, ItemStack stack, HumanoidArm arm, PoseStack pose, SubmitNodeCollector out, int light, CallbackInfo ci
   ) {
      if (Poser.things(state, stack, arm, pose, out, light)) {
         ci.cancel();
      }
   }
}
