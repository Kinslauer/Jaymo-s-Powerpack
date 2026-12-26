package com.jaymoskitchen.pw.client.fishing.mixin;

import com.jaymoskitchen.pw.client.fishing.FishLean;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A fish is drawn at its slant ({@link FishLean}). */
@Mixin(LivingEntityRenderer.class)
abstract class FishLeanMixin {
	@Inject(
		method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
		at = @At("TAIL"))
	private void jaymoskitchen$fishSlant(LivingEntity entity, LivingEntityRenderState state, float partialTicks, CallbackInfo ci) {
		FishLean.extract(entity, state);
	}

	@Inject(method = "setupRotations", at = @At("TAIL"))
	private void jaymoskitchen$fishLean(LivingEntityRenderState state, PoseStack poseStack, float bodyRot, float entityScale, CallbackInfo ci) {
		FishLean.rotate(state, poseStack, entityScale);
	}
}
