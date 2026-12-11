package com.jaymoskitchen.pw.client.mixin;

import com.jaymoskitchen.pw.client.jump.StepSquash;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A player stepped on is drawn squeezed down a moment (StepSquash): the avatar renderer scales its bodies itself. */
@Mixin(AvatarRenderer.class)
abstract class StepSquashAvatarMixin {
	@Inject(method = "scale(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;)V", at = @At("HEAD"))
	private void jaymoskitchen$squash(AvatarRenderState state, PoseStack pose, CallbackInfo ci) {
		StepSquash.scale(state, pose);
	}
}
