package com.jaymoskitchen.pw.client.mixin;

import com.jaymoskitchen.pw.client.combat.HitWeightClient;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A body struck flashes white for a moment before the red tint (HitWeightClient). */
@Mixin(LivingEntityRenderer.class)
abstract class HitFlashMixin {
	@Inject(
		method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
		at = @At("TAIL"))
	private void jaymoskitchen$hitFlash(LivingEntity entity, LivingEntityRenderState state, float partialTicks, CallbackInfo ci) {
		HitWeightClient.extract(entity, state);
	}

	@ModifyReturnValue(method = "getOverlayCoords", at = @At("RETURN"))
	private static int jaymoskitchen$hitFlashOverlay(int overlay, LivingEntityRenderState state, float whiteOverlayProgress) {
		return HitWeightClient.overlay(state, overlay);
	}
}
