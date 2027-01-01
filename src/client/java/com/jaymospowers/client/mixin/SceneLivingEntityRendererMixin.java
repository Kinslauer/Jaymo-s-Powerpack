package com.jaymospowers.client.mixin;

import com.jaymospowers.client.finisher.ScenePose;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Two bodies acting a move out together ({@link ScenePose}): the whole turning of the body wrapped, so a body is put where the
 * scene has it whatever its own renderer and every other pose made of it.
 */
@Mixin(value = LivingEntityRenderer.class, priority = 2600)
abstract class SceneLivingEntityRendererMixin {
	@Inject(
		method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
		at = @At("TAIL"))
	private void jaymospowers$sceneState(LivingEntity entity, LivingEntityRenderState state, float partialTicks, CallbackInfo ci) {
		if (!(state instanceof AvatarRenderState)) {
			// (a player's own, once the avatar renderer has read the rest: SceneAvatarRendererMixin)
			ScenePose.extract(entity, state, partialTicks);
		}
	}

	@WrapOperation(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;"
		+ "Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;setupRotations("
			+ "Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V"))
	private void jaymospowers$scenePlace(LivingEntityRenderer<?, ?, ?> renderer, LivingEntityRenderState state, PoseStack poseStack,
		float bodyRot, float scale, Operation<Void> original) {
		if (!ScenePose.on(state)) {
			original.call(renderer, state, poseStack, bodyRot, scale);
			return;
		}
		PoseStack.Pose before = poseStack.last().copy();
		original.call(renderer, state, poseStack, bodyRot, scale);
		ScenePose.rotate(state, poseStack, before, scale);
	}
}
