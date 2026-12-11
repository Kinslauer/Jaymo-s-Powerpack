package com.jaymoskitchen.pw.client.mixin;

import com.jaymoskitchen.pw.client.jump.StepSquash;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A body stepped on is drawn squeezed down a moment (StepSquash). Players are scaled in StepSquashAvatarMixin. */
@Mixin(LivingEntityRenderer.class)
abstract class StepSquashMixin {
	@Inject(
		method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
		at = @At("TAIL"))
	private void jaymoskitchen$squashState(LivingEntity entity, LivingEntityRenderState state, float partialTicks, CallbackInfo ci) {
		StepSquash.extract(entity, state, partialTicks);
	}

	@Inject(method = "scale", at = @At("HEAD"))
	private void jaymoskitchen$squash(LivingEntityRenderState state, PoseStack pose, CallbackInfo ci) {
		StepSquash.scale(state, pose);
	}
}
