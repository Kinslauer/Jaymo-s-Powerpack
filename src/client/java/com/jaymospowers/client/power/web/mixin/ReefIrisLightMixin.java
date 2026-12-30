package com.jaymospowers.client.power.web.mixin;

import com.jaymospowers.client.power.web.ReefLight;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A shader pack lights the world by its own rules and never sees the Black Reef's beat ({@link ReefLight}); what it does ask for is how
 * well you see in the dark, so the beat and the star's light are told to it as that. Skipped when Iris isn't there.
 */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.uniforms.CommonUniforms", remap = false)
abstract class ReefIrisLightMixin {
	@Inject(method = "getNightVision", at = @At("RETURN"), cancellable = true, require = 0)
	private static void jaymospowers$beat(CallbackInfoReturnable<Float> cir) {
		float light = ReefLight.sight();
		if (light > cir.getReturnValueF()) {
			cir.setReturnValue(light);
		}
	}
}
