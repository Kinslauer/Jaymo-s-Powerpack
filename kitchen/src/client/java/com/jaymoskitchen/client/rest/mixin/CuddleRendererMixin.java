package com.jaymoskitchen.client.rest.mixin;

import com.jaymoskitchen.client.rest.CuddlePose;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Two asleep in one bed, and one alone on the floor, laid as {@link CuddlePose} has them. */
@Mixin(LivingEntityRenderer.class)
abstract class CuddleRendererMixin {
	@Inject(
		method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
		at = @At("TAIL"))
	private void jaymoskitchen$cuddleState(LivingEntity entity, LivingEntityRenderState state, float partialTicks, CallbackInfo ci) {
		CuddlePose.extract(entity, state, partialTicks);
	}

	@Inject(method = "setupRotations", at = @At("TAIL"))
	private void jaymoskitchen$cuddleLay(LivingEntityRenderState state, PoseStack poseStack, float bodyRot, float entityScale, CallbackInfo ci) {
		CuddlePose.rotate(state, poseStack, entityScale);
	}
}
