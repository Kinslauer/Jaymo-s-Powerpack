package com.jaymospowers.test.flesh.mixin;

import com.jaymospowers.test.flesh.FleshMoves;
import com.jaymospowers.test.flesh.Force;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Test-only: one shadowboxing move over and over, in place of the next of a string. */
@Pseudo
@Mixin(targets = "com.jaymospowers.core.Shadowbox", remap = false)
abstract class ForcedBoxingMixin {
	@Inject(method = "step", at = @At("HEAD"), cancellable = true, require = 0)
	private static void flesh$step(final long ticks, final int combos, final CallbackInfoReturnable<Object> cir) {
		if (Force.boxing != null) {
			cir.setReturnValue(FleshMoves.boxingStep(ticks));
		}
	}
}
