package com.jaymospowers.client.power.smoke.mixin;

import com.jaymospowers.client.power.smoke.SmokePowerClient;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A Smoke Double is drawn in smoke grey ({@link SmokePowerClient#tint}). */
@Mixin(LivingEntityRenderer.class)
abstract class SmokeDoubleTintMixin {
	@Inject(method = "getModelTint", at = @At("RETURN"), cancellable = true)
	private void jaymospowers$smokeDouble(LivingEntityRenderState state, CallbackInfoReturnable<Integer> cir) {
		int tint = SmokePowerClient.tint(state, cir.getReturnValue());
		if (tint != cir.getReturnValue()) {
			cir.setReturnValue(tint);
		}
	}
}
