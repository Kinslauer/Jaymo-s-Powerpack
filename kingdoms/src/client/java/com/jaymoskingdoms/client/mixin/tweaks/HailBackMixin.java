package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.client.HailsClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Left click with the hail wheel up goes back ({@link HailsClient#back}): out of an open topic to the topics, or the wheel
 * back in place of what you just said. Holding it then neither swings nor digs. Anywhere else the click is as it always was.
 * Ahead of the default priority so Better Combat doesn't take the click first.
 */
@Mixin(value = Minecraft.class, priority = 900)
abstract class HailBackMixin {
	@Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$hailBack(CallbackInfoReturnable<Boolean> cir) {
		if (HailsClient.back()) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$hailBackHeld(boolean down, CallbackInfo ci) {
		if (HailsClient.backHeld()) {
			ci.cancel();
		}
	}
}
