package com.jaymoskitchen.pw.client.mixin;

import com.jaymoskitchen.pw.client.combat.StaggerPose;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A body staggered by a hard blow reels (see StaggerPose): the reel is read, and the body knocked back onto its heels. A body
 * shoving, bashing or kicking (BashPose) leans and turns into it the same way.
 */
@Mixin(LivingEntityRenderer.class)
abstract class StaggerLivingEntityRendererMixin {
	@Inject(method = "setupRotations", at = @At("TAIL"))
	private void jaymoskitchen$staggerTip(LivingEntityRenderState state, PoseStack poseStack, float bodyRot, float entityScale, CallbackInfo ci) {
		StaggerPose.rotate(state, poseStack);
		com.jaymoskitchen.pw.client.combat.BashPose.rotate(state, poseStack);
	}

	@Inject(
		method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
		at = @At("TAIL"))
	private void jaymoskitchen$staggerReel(LivingEntity entity, LivingEntityRenderState state, float partialTicks, CallbackInfo ci) {
		StaggerPose.extract(entity, state, partialTicks);
		com.jaymoskitchen.pw.client.combat.BashPose.extract(entity, state, partialTicks);
	}
}
