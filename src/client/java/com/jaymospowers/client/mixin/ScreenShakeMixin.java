package com.jaymospowers.client.mixin;

import com.jaymospowers.client.ScreenShake;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The screen shakes with the hurt bob (see ScreenShake); the barrel roll and the dodge's roll turn the view there too. */
@Mixin(GameRenderer.class)
abstract class ScreenShakeMixin {
	@Inject(method = "bobHurt", at = @At("TAIL"))
	private void jaymospowers$shake(CameraRenderState cameraState, PoseStack poseStack, CallbackInfo ci) {
		ScreenShake.apply(cameraState, poseStack);
		float partialTicks = net.minecraft.client.Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
		// a finishing blow pushes the view in a touch (HitWeightClient)
		com.jaymospowers.client.FlightRolls.applyCamera(poseStack, partialTicks);
		// (0.15.74) the dodge's roll turns the first-person view over too
		com.jaymospowers.client.fight.EvadePose.applyCamera(poseStack, partialTicks);
		// a wall run rolls the view a little away from the wall
		com.jaymospowers.client.freerun.CameraFollow.applyCamera(poseStack, partialTicks);
		// (Motion patch 1) a jumpy player looks back over the shoulder while fleeing
		com.jaymospowers.client.PanicCam.applyCamera(poseStack, partialTicks);
		// a turning kick takes the view right round with it
		com.jaymospowers.client.fight.SwingPose.applyCamera(poseStack, partialTicks);
		// spun too long: the view rolls as the world keeps turning
		com.jaymospowers.client.wounds.SpinDizzyHud.applyCamera(poseStack, partialTicks);
		// looking down a strong scope, the view drifts (GunHandling)
		com.jaymospowers.client.armory.GunHandling.applyCamera(poseStack, partialTicks);
		// drifting down through the sky, the view sways like a leaf (SkyDrift)
		com.jaymospowers.client.aether.CloudSeaWind.applyCamera(poseStack, partialTicks);
		// swinging, the view leans toward the web, and goes round once with a flip
		com.jaymospowers.client.power.web.WebView.applyCamera(poseStack, partialTicks);
		// flying a ship, the view leans with it and shakes under boost
		com.jaymospowers.client.power.zfighter.pod.ShipView.applyCamera(poseStack, partialTicks);
	}
}
