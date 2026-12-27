package com.jaymospowers.client.mixin;

import com.jaymospowers.client.wounds.VictimPose;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** One being finished on their feet or in their sleep reacts to the blows ({@link VictimPose}). */
@Mixin(LivingEntityRenderer.class)
abstract class VictimLivingEntityRendererMixin {
	@Inject(method = "setupRotations", at = @At("TAIL"))
	private void jaymospowers$victimTip(LivingEntityRenderState state, PoseStack poseStack, float bodyRot, float entityScale, CallbackInfo ci) {
		VictimPose.rotate(state, poseStack);
	}

	@Inject(
		method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
		at = @At("TAIL"))
	private void jaymospowers$victim(LivingEntity entity, LivingEntityRenderState state, float partialTicks, CallbackInfo ci) {
		VictimPose.extract(entity, state, partialTicks);
	}
}
