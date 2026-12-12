package com.jaymospowers.client.mixin;

import com.jaymospowers.client.combat.StaggerPose;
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
 * One being finished on their feet or in their sleep reacts to the blows (VictimPose).
 */
@Mixin(LivingEntityRenderer.class)
abstract class StaggerLivingEntityRendererMixin {
	@Inject(method = "setupRotations", at = @At("TAIL"))
	private void jaymospowers$staggerTip(LivingEntityRenderState state, PoseStack poseStack, float bodyRot, float entityScale, CallbackInfo ci) {
		StaggerPose.rotate(state, poseStack);
		com.jaymospowers.client.combat.BashPose.rotate(state, poseStack);
		com.jaymospowers.client.wounds.VictimPose.rotate(state, poseStack);
	}

	@Inject(
		method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
		at = @At("TAIL"))
	private void jaymospowers$staggerReel(LivingEntity entity, LivingEntityRenderState state, float partialTicks, CallbackInfo ci) {
		StaggerPose.extract(entity, state, partialTicks);
		com.jaymospowers.client.combat.BashPose.extract(entity, state, partialTicks);
		com.jaymospowers.client.wounds.VictimPose.extract(entity, state, partialTicks);
	}
}
