package com.jaymoskingdoms.client.mixin.icyhorses;

import icy.betterhorses.net.client.HorseAutodriveController;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Keeps Icy's double-tap forward autodrive inert so Kingdoms' own cruise (EquestrianClient) owns double-tap W.
 */
@Pseudo
@Mixin(targets = "icy.betterhorses.net.client.HorseAutodriveController", remap = false)
abstract class IcyAutodriveMixin {
	@Inject(method = "tick(JZIZZZZFF)Licy/betterhorses/net/client/HorseAutodriveController$Output;",
		at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymoskingdoms$passThrough(long gameTime, boolean mounted, int horseId, boolean forward, boolean back,
		boolean left, boolean right, float forwardImpulse, float leftImpulse,
		CallbackInfoReturnable<HorseAutodriveController.Output> cir) {
		cir.setReturnValue(new HorseAutodriveController.Output(false, forward, back, left, right, forwardImpulse, leftImpulse));
	}
}
