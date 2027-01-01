package com.jaymospowers.client.power.web.mixin;

import com.jaymospowers.client.power.web.WebHulkLimbs;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** What the symbiote's big body holds is drawn in its own hand, at the end of its longer arm (see WebHulkLimbs). */
@Mixin(PlayerModel.class)
abstract class WebHulkHandMixin {
	@Inject(
		method = "translateToHand(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;)V",
		at = @At("TAIL"))
	private void jaymospowers$bigHand(AvatarRenderState state, HumanoidArm arm, PoseStack poseStack, CallbackInfo ci) {
		WebHulkLimbs.toHand(state, arm, poseStack);
	}
}
