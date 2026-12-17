package com.jaymoskitchen.pw.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The freerun poses read onto the render state, and their leans and turns of the whole body. */
@Mixin(LivingEntityRenderer.class)
abstract class FreerunLivingRendererMixin {
	@Inject(method = "setupRotations", at = @At("TAIL"))
	private void jaymoskitchen$freerunLean(LivingEntityRenderState state, PoseStack poseStack, float bodyRot, float entityScale, CallbackInfo ci) {
		com.jaymoskitchen.pw.client.freerun.BalancePose.rotate(state, poseStack, entityScale);
		com.jaymoskitchen.pw.client.freerun.RunPose.rotate(state, poseStack, entityScale);
		com.jaymoskitchen.pw.client.freerun.UpRunPose.rotate(state, poseStack, entityScale);
		com.jaymoskitchen.pw.client.freerun.moves.RunMovesPose.rotate(state, poseStack, entityScale);
		com.jaymoskitchen.pw.client.power.web.WebWallRunPose.rotate(state, poseStack, entityScale);
		com.jaymoskitchen.pw.client.power.web.WebParkourPose.rotate(state, poseStack, entityScale);
		com.jaymoskitchen.pw.client.freerun.WeaponStabPose.rotate(state, poseStack, entityScale);
	}

	@Inject(
		method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
		at = @At("TAIL"))
	private void jaymoskitchen$freerunState(LivingEntity entity, LivingEntityRenderState state, float partialTicks, CallbackInfo ci) {
		com.jaymoskitchen.pw.client.freerun.BalancePose.extract(entity, state, partialTicks);
		com.jaymoskitchen.pw.client.freerun.RunPose.extract(entity, state, partialTicks);
		com.jaymoskitchen.pw.client.freerun.UpRunPose.extract(entity, state, partialTicks);
		com.jaymoskitchen.pw.client.freerun.moves.RunMovesPose.extract(entity, state, partialTicks);
		com.jaymoskitchen.pw.client.power.web.WebWallRunPose.extract(entity, state, partialTicks);
		com.jaymoskitchen.pw.client.power.web.WebParkourPose.extract(entity, state, partialTicks);
		com.jaymoskitchen.pw.client.freerun.WeaponStabPose.extract(entity, state, partialTicks);
	}
}
