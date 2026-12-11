package com.jaymoskitchen.pw.client.fishing.mixin;

import com.jaymoskitchen.pw.client.fishing.FishCarryPose;
import com.jaymoskitchen.pw.core.Carry;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A live fish held by the tail ({@link FishCarryPose}): drawn up in the hand, and not culled for being drawn there. */
@Mixin(value = LivingEntityRenderer.class, priority = 2000)
abstract class FishCarryLivingRendererMixin {
	@Inject(
		method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
		at = @At("TAIL"))
	private void jaymoskitchen$fishState(LivingEntity entity, LivingEntityRenderState state, float partialTicks, CallbackInfo ci) {
		FishCarryPose.extract(entity, state, partialTicks);
	}

	@Inject(method = "getBoundingBoxForCulling(Lnet/minecraft/world/entity/LivingEntity;F)Lnet/minecraft/world/phys/AABB;",
		at = @At("RETURN"), cancellable = true)
	private void jaymoskitchen$fishCulling(LivingEntity entity, float partialTicks, CallbackInfoReturnable<AABB> cir) {
		if (Carry.isCarried(entity)) {
			cir.setReturnValue(cir.getReturnValue().inflate(1.0).expandTowards(0.0, 2.0, 0.0));
		}
	}

	@Inject(method = "setupRotations", at = @At("TAIL"))
	private void jaymoskitchen$fishHold(LivingEntityRenderState state, PoseStack poseStack, float bodyRot, float entityScale, CallbackInfo ci) {
		FishCarryPose.rotate(state, poseStack, entityScale);
	}
}
