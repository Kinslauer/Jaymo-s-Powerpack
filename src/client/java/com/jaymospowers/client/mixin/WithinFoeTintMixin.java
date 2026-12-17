package com.jaymospowers.client.mixin;

import com.jaymospowers.client.combat.WithinFoeLook;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The Within's opponents drawn grey ({@link WithinFoeLook}). */
@Mixin(LivingEntityRenderer.class)
abstract class WithinFoeTintMixin {
	@Inject(
		method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
		at = @At("TAIL"))
	private void jaymospowers$withinFoe(LivingEntity entity, LivingEntityRenderState state, float partialTicks, CallbackInfo ci) {
		WithinFoeLook.extract(entity, state);
	}

	@Inject(method = "getModelTint", at = @At("RETURN"), cancellable = true)
	private void jaymospowers$withinFoeTint(LivingEntityRenderState state, CallbackInfoReturnable<Integer> cir) {
		int tint = WithinFoeLook.tint(state, cir.getReturnValue());
		if (tint != cir.getReturnValue()) {
			cir.setReturnValue(tint);
		}
	}
}
