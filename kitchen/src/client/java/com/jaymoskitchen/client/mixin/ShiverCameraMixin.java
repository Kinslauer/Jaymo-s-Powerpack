package com.jaymoskitchen.client.mixin;

import com.jaymoskitchen.client.climate.ShiverView;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Shivering trembles the view side to side ({@link ShiverView#applyCamera}), where the hurt bob turns it. */
@Mixin(GameRenderer.class)
abstract class ShiverCameraMixin {
	@Inject(method = "bobHurt", at = @At("TAIL"))
	private void jaymoskitchen$shiverTremble(CameraRenderState cameraState, PoseStack poseStack, CallbackInfo ci) {
		float partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
		ShiverView.applyCamera(poseStack, partial);
		// (Cold Sweat picks) and heatstroke's slow drift
		com.jaymoskitchen.client.climate.HeatSway.applyCamera(poseStack, partial);
	}
}
