package com.jaymospowers.client.power.nanite.mixin;

import com.jaymospowers.client.power.nanite.cloud.CloudRegistry;
import com.jaymospowers.client.power.nanite.look.ThrustLook;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Flying on thrusters or reeled in by the grapple arm: once the game has posed a player, put them in that pose (see ThrustLook, GrappleLook). */
@Mixin(HumanoidModel.class)
public abstract class ThrustPoseMixin {
	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
	private void nanotech$thrustPose(final HumanoidRenderState state, final CallbackInfo ci) {
		if (!(state instanceof FabricRenderState data)) {
			return;
		}
		// the legs form: the game's own legs aren't drawn (NaniteLegs draws the nanites' instead)
		com.jaymospowers.client.power.nanite.look.NaniteLegs.hideLegs((HumanoidModel<?>) (Object) this, state);
		final ThrustLook.Pose thrust = data.getData(CloudRegistry.THRUST);
		if (thrust != null && thrust.posed()) {
			ThrustLook.pose((HumanoidModel<?>) (Object) this, state, thrust);
		}
		// the grapple arm reaching for the spot it grabbed
		final com.jaymospowers.client.power.nanite.look.GrappleLook.Pose grapple = data.getData(CloudRegistry.GRAPPLE);
		if (grapple != null && grapple.any()) {
			com.jaymospowers.client.power.nanite.look.GrappleLook.pose((HumanoidModel<?>) (Object) this, state, grapple);
		}
		// the nano tool's other hand, darting out for what a dug block dropped
		final com.jaymospowers.client.power.nanite.look.GrabLook.Pose grab = data.getData(CloudRegistry.GRAB);
		if (grab != null && grab.any()) {
			com.jaymospowers.client.power.nanite.look.GrabLook.pose((HumanoidModel<?>) (Object) this, state, grab);
		}
		// a nano tool: the Rig's arm form poses (the blade's guard, the drill's spin while it digs)
		final com.jaymospowers.client.power.nanite.look.ToolLook.Pose tool = data.getData(CloudRegistry.TOOL);
		if (tool != null && tool.any()) {
			com.jaymospowers.client.power.nanite.look.ToolLook.pose((HumanoidModel<?>) (Object) this, tool, state.swingAnimation > 0.0F, state.ageInTicks);
		}
		// a barrage: both arms pounding out ahead (Andy 2026-12-10, pick b7)
		final Float barrage = data.getData(CloudRegistry.BARRAGE);
		if (barrage != null) {
			com.jaymospowers.client.power.nanite.look.BarrageLook.pose((HumanoidModel<?>) (Object) this, state, barrage);
		}
		// a superhero landing: down on one knee
		final com.jaymospowers.client.power.nanite.look.LandingLook.Pose landing = data.getData(CloudRegistry.LANDING);
		if (landing != null && landing.any()) {
			com.jaymospowers.client.power.nanite.look.LandingLook.pose((HumanoidModel<?>) (Object) this, state, landing);
		}
	}
}
