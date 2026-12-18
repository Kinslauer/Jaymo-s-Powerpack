package com.jaymospowers.client.mixin.tacz;

import com.jaymospowers.client.armory.TaczReloadPaceClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A hurried reload on your own screen ({@link com.jaymospowers.armory.TaczReloadPace}): TaCZ's animations move on by
 * the time gone since they last moved, and while your reload is hurried that time counts that many times over (or less, for a slowed one), so the
 * hands keep up with the rounds going in.
 */
@Pseudo
@Mixin(targets = "com.tacz.guns.api.client.animation.ObjectAnimationRunner", remap = false)
abstract class TaczReloadAnimPaceMixin {
	@Inject(method = "consumeElapsedNs", at = @At("RETURN"), cancellable = true, require = 0)
	private void jaymospowers$hurry(CallbackInfoReturnable<Long> cir) {
		float pace = TaczReloadPaceClient.pace();
		if (pace != 1.0F) {
			cir.setReturnValue((long) (cir.getReturnValueJ() * pace));
		}
	}
}
