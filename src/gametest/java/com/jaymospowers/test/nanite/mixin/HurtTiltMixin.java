package com.jaymospowers.test.nanite.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.jaymospowers.test.nanite.FixedCamera;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Test-only: a pinned camera is an onlooker, so it doesn't tilt when the player is hurt or dies. */
@Mixin(GameRenderer.class)
public abstract class HurtTiltMixin {
	@Inject(method = "bobHurt", at = @At("HEAD"), cancellable = true)
	private void nanotechTest$noTilt(final CameraRenderState cameraState, final PoseStack poseStack, final CallbackInfo ci) {
		if (FixedCamera.active) {
			ci.cancel();
		}
	}
}
