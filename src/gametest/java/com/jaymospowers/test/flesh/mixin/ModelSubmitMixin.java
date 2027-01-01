package com.jaymospowers.test.flesh.mixin;

import com.jaymospowers.test.flesh.Recorder;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Test-only: remembers in whose drawing this was submitted. */
@Mixin(ModelFeatureRenderer.Submit.class)
abstract class ModelSubmitMixin {
	@Inject(method = "<init>", at = @At("RETURN"))
	private void flesh$made(final CallbackInfo ci) {
		Recorder.submitted(this);
	}
}
