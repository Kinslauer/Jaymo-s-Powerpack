package com.jaymoskitchen.pw.client.mixin;

import com.jaymoskitchen.pw.client.MeditatePose;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Meditating or shadowboxing (see MeditatePose): read onto the render state; the body sunk to the ground or into the stance. */
@Mixin(AvatarRenderer.class)
abstract class MeditateAvatarRendererMixin {
	@Inject(
		method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
		at = @At("TAIL"))
	private void jaymoskitchen$meditateState(Avatar entity, AvatarRenderState state, float partialTicks, CallbackInfo ci) {
		MeditatePose.extract(entity, state, partialTicks);
		com.jaymoskitchen.pw.client.ShadowArtsPose.extract(entity, state, partialTicks);
		com.jaymoskitchen.pw.client.EmotePose.extract(entity, state, partialTicks);
	}

	@Inject(
		method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V",
		at = @At("TAIL"))
	private void jaymoskitchen$meditateSink(AvatarRenderState state, PoseStack poseStack, float bodyRot, float entityScale, CallbackInfo ci) {
		MeditatePose.rotate(state, poseStack);
	}
}
