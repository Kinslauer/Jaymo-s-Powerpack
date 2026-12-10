package com.jaymoskitchen.pw.client.mixin.geo;

import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.RenderPassInfo;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** GeckoLib beasts get the combat's whole-body moments too (a wind-up, a hard-hit rock, a recoil, a stun). Only with GeckoLib. */
@Mixin(value = GeoEntityRenderer.class, remap = false)
abstract class CombatGeoRendererMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/entity/state/EntityRenderState;F)V",
		at = @At("TAIL"))
	private void jaymoskitchen$beastState(Entity entity, EntityRenderState state, float partialTicks, CallbackInfo ci) {
		if (entity instanceof LivingEntity living && state instanceof LivingEntityRenderState livingState) {
			com.jaymoskitchen.pw.client.combat.BeastMomentsClient.extract(living, livingState, partialTicks);
		}
	}

	@Inject(method = "applyRotations", at = @At("RETURN"))
	private void jaymoskitchen$beastTurn(RenderPassInfo<?> info, PoseStack poseStack, float nativeScale, CallbackInfo ci) {
		if ((Object) info.renderState() instanceof LivingEntityRenderState state && state.deathTime <= 0.0F) {
			com.jaymoskitchen.pw.client.combat.BeastMomentsClient.rotate(state, poseStack);
		}
	}
}
