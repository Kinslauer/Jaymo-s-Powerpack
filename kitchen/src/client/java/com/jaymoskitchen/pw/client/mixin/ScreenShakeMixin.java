package com.jaymoskitchen.pw.client.mixin;

import com.jaymoskitchen.pw.client.ScreenShake;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The screen shakes with the hurt bob (see ScreenShake), and a finishing blow pushes the view in a touch (HitWeightClient). The dodge's roll and the wall run's lean are the freerun's ({@code FreerunCameraMixin}). */
@Mixin(GameRenderer.class)
abstract class ScreenShakeMixin {
	@Inject(method = "bobHurt", at = @At("TAIL"))
	private void jaymoskitchen$shake(CameraRenderState cameraState, PoseStack poseStack, CallbackInfo ci) {
		ScreenShake.apply(cameraState, poseStack);
		float partialTicks = net.minecraft.client.Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
		com.jaymoskitchen.pw.client.combat.HitWeightClient.applyCamera(poseStack, partialTicks);
	}
}
