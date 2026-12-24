package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.client.SolmeriPose;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A Solmeri in flight leans and banks as a whole (see {@link SolmeriPose}). */
@Mixin(AvatarRenderer.class)
abstract class SolmeriPoseRendererMixin {
	@Inject(
		method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
		at = @At("TAIL"))
	private void jaymoskingdoms$solmeriState(Avatar entity, AvatarRenderState state, float partialTicks, CallbackInfo ci) {
		SolmeriPose.extract(entity, state, partialTicks);
	}

	@Inject(method = "setupRotations", at = @At("TAIL"))
	private void jaymoskingdoms$solmeriTilt(AvatarRenderState state, PoseStack poseStack, float bodyRot, float entityScale, CallbackInfo ci) {
		SolmeriPose.rotate(state, poseStack);
	}
}
