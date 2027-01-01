package com.jaymospowers.test.flesh.mixin;

import com.jaymospowers.test.flesh.Force;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Test-only: a symbiote's suit plays the clip a case asks for, whichever it looked for. */
@Pseudo
@Mixin(targets = "com.jaymospowers.client.power.web.model.SymbioteBbModel", remap = false)
abstract class ForcedSuitClipMixin {
	@Inject(method = "findAnimation", at = @At("HEAD"), cancellable = true, require = 0)
	private void flesh$clip(final CallbackInfoReturnable<Object> cir) {
		final Object clip = Force.suitClip(this);
		if (clip != null) {
			cir.setReturnValue(clip);
		}
	}
}
