package com.jaymoskitchen.pw.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The dodge's roll turns the first-person view over; a wall run rolls it a little away from the wall. */
@Mixin(GameRenderer.class)
abstract class FreerunCameraMixin {
	@Inject(method = "bobHurt", at = @At("TAIL"))
	private void jaymoskitchen$freerunView(CameraRenderState cameraState, PoseStack poseStack, CallbackInfo ci) {
		float partialTicks = net.minecraft.client.Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
		com.jaymoskitchen.pw.client.stamina.EvadePose.applyCamera(poseStack, partialTicks);
		com.jaymoskitchen.pw.client.freerun.CameraFollow.applyCamera(poseStack, partialTicks);
	}
}
