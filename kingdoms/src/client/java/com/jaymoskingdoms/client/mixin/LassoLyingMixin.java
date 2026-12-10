package com.jaymoskingdoms.client.mixin;

import com.jaymoskingdoms.client.forms.LassoPose;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Someone hogtied by a lasso is laid on their side (LassoPose), and so is one asleep at a camp's night (CampSleepPose) and a
 * captive curled up faking sick (FeignPose).
 */
@Mixin(LivingEntityRenderer.class)
abstract class LassoLyingMixin {
	@Inject(method = "setupRotations", at = @At("TAIL"))
	private void jaymoskingdoms$hogtiedLying(LivingEntityRenderState state, PoseStack poseStack, float bodyRot, float entityScale, CallbackInfo ci) {
		LassoPose.rotate(state, poseStack, entityScale);
		com.jaymoskingdoms.client.CampSleepPose.rotate(state, poseStack, entityScale);
		// and one curled up faking sick, and the captor bent over them (FeignPose)
		com.jaymoskingdoms.client.FeignPose.rotate(state, poseStack, entityScale);
		// and two asleep in one bed, laid together (CuddlePose)
		com.jaymoskingdoms.client.CuddlePose.rotate(state, poseStack, entityScale);
	}
}
