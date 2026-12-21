package com.jaymoskitchen.client.handicap.mixin;

import com.jaymoskitchen.client.handicap.HopPose;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A mob on one leg is drawn hopping on it (see HopPose). */
@Mixin(LivingEntityRenderer.class)
abstract class HopRendererMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
		at = @At("TAIL"))
	private void jaymoskitchen$hop(LivingEntity entity, LivingEntityRenderState state, float partialTicks, CallbackInfo ci) {
		HopPose.extract(entity, state);
	}

	@Inject(method = "setupRotations", at = @At("TAIL"))
	private void jaymoskitchen$hopUp(LivingEntityRenderState state, PoseStack poseStack, float bodyRot, float entityScale, CallbackInfo ci) {
		HopPose.rotate(state, poseStack, entityScale);
	}
}
