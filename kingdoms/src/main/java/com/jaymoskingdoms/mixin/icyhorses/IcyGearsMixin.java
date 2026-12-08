package com.jaymoskingdoms.mixin.icyhorses;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Leaves ridden horse speed to Kingdoms' five-gait Equestrian system instead of Icy's gear multiplier.
 */
@Pseudo
@Mixin(targets = "icy.betterhorses.net.BhGears", remap = false)
abstract class IcyGearsMixin {
	@Inject(method = "riddenSpeed(IF)F", at = @At("HEAD"), cancellable = true, require = 0)
	private static void jaymoskingdoms$passSpeedThrough(int gear, float baseSpeed, CallbackInfoReturnable<Float> cir) {
		cir.setReturnValue(baseSpeed);
	}
}
