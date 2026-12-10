package com.jaymospowers.client.power.nanite.mixin;

import com.jaymospowers.client.power.nanite.cloud.CloudRegistry;
import com.jaymospowers.client.power.nanite.look.LandingLook;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The nanite folk who aren't players (the Mad Tinkerer and his copies, NanoNpcs) land the nanites' way on their own bodies
 * (Andy's nanite pick D9): the knee landing's pose is laid on any humanoid model by ThrustPoseMixin once it's on the state.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class NpcLandingMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
		at = @At("TAIL"))
	private void nanotech$npcLanding(final LivingEntity entity, final LivingEntityRenderState state, final float partialTicks, final CallbackInfo ci) {
		if (entity instanceof Player || state instanceof AvatarRenderState || !(state instanceof HumanoidRenderState)) {
			return;
		}
		final LandingLook.Pose pose = LandingLook.of(entity.getId(), state.walkAnimationSpeed > 0.2F);
		((FabricRenderState) state).setData(CloudRegistry.LANDING, pose.any() ? pose : null);
	}
}
