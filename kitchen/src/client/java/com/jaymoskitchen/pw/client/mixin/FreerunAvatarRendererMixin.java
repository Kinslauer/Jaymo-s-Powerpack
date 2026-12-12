package com.jaymoskitchen.pw.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The slide's lie-back (after the player's own fields, see RunPose), the dodge roll's tumble (see EvadePose) and a
 * swing's lead foot (see LeadFoot).
 */
@Mixin(AvatarRenderer.class)
abstract class FreerunAvatarRendererMixin {
	@Inject(
		method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
		at = @At("TAIL"))
	private void jaymoskitchen$freerunAvatar(Avatar entity, AvatarRenderState state, float partialTicks, CallbackInfo ci) {
		com.jaymoskitchen.pw.client.freerun.RunPose.extractAvatar(entity, state, partialTicks);
		com.jaymoskitchen.pw.client.stamina.EvadePose.extract(entity, state, partialTicks);
		// and which foot leads the swing (see LeadFoot)
		com.jaymoskitchen.pw.client.combat.LeadFoot.extract(entity, state);
	}

	@Inject(
		method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V",
		at = @At("TAIL"))
	private void jaymoskitchen$dodgeRoll(AvatarRenderState state, PoseStack poseStack, float bodyRot, float entityScale, CallbackInfo ci) {
		com.jaymoskitchen.pw.client.stamina.EvadePose.rotate(state, poseStack, bodyRot, entityScale);
	}
}
