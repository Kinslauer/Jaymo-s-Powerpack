package com.jaymoskitchen.client.mixin;

import com.geckolib.animation.object.EasingType;
import com.geckolib.animation.state.ControllerState;
import com.geckolib.animation.state.EasingState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A bone whose first smoothed key comes after its animation's start waits at it. GeckoLib ran the curve back from that key,
 * to thousands of turns, so until then the bone lay another way every frame (the bogre's left leg, each step).
 */
@Mixin(EasingType.CatmullRomEasing.class)
abstract class GeoEarlyKeyMixin {
	@Inject(method = "apply(Lcom/geckolib/animation/state/EasingState;Lcom/geckolib/animation/state/ControllerState;)D", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$wait(EasingState easing, ControllerState state, CallbackInfoReturnable<Double> cir) {
		if (easing.delta() < 0.0) {
			cir.setReturnValue(easing.fromValue());
		}
	}
}
