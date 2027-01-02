package com.wope.armorrebalance.core.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wope.armorrebalance.core.client.Hands;
import com.wope.darkscythe.DeathShows;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class FirstPersonMixin {
   @Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
   private void darkscythe$hands(
      PlayerRenderState player, FirstPersonHandsAndItemsRenderState state, float pt, float xRot, InteractionHand hand, float attack, ItemStack stack,
      float height, PoseStack pose, SubmitNodeCollector out, int light, CallbackInfo ci
   ) {
      if (DeathShows.hand(hand, pose, out, light, pt) || Hands.hand(hand, pose, out, light, pt)) {
         ci.cancel();
      }
   }
}
