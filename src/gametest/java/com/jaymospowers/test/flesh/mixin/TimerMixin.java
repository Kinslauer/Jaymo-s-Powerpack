package com.jaymospowers.test.flesh.mixin;

import com.jaymospowers.test.flesh.FleshClock;
import net.minecraft.client.DeltaTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Test-only: while filming, the game's own pictures are of the tick's start. They fell wherever in the tick its timer had begun, which
 * differs from run to run: after the film's own pictures of that tick, and every clip GeckoLib had just begun stopped, as its time went back.
 */
@Mixin(DeltaTracker.Timer.class)
abstract class TimerMixin {
	@Inject(method = "getGameTimeDeltaPartialTick", at = @At("HEAD"), cancellable = true)
	private void flesh$first(final boolean ignoreFrozen, final CallbackInfoReturnable<Float> cir) {
		if (FleshClock.runs()) {
			cir.setReturnValue(0.001F);
		}
	}
}
