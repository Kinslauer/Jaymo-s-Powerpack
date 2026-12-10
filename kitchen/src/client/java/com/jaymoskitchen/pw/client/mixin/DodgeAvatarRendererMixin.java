package com.jaymoskitchen.pw.client.mixin;

import com.jaymoskitchen.pw.client.stamina.EvadePose;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** (0.15.74) The dodge's roll (see EvadePose): read onto the render state; the tumble turned after the body faces its way. */
@Mixin(AvatarRenderer.class)
abstract class DodgeAvatarRendererMixin {
	@Inject(
		method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
		at = @At("TAIL"))
	private void jaymoskitchen$dodgeState(Avatar entity, AvatarRenderState state, float partialTicks, CallbackInfo ci) {
		com.jaymoskitchen.pw.client.combat.FieryCombatClient.extractRoll(entity, state);
		EvadePose.extract(entity, state, partialTicks);
	}

	@Inject(
		method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V",
		at = @At("TAIL"))
	private void jaymoskitchen$dodgeRoll(AvatarRenderState state, PoseStack poseStack, float bodyRot, float entityScale, CallbackInfo ci) {
		com.jaymoskitchen.pw.client.combat.FieryCombatClient.rotateRoll(state, poseStack, bodyRot);
		EvadePose.rotate(state, poseStack, bodyRot, entityScale);
	}
}
