package com.jaymospowers.test.flesh.mixin;

import com.jaymospowers.test.flesh.Recorder;
import net.minecraft.client.renderer.feature.ItemFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Test-only: records an item's quads as boxes. */
@Mixin(ItemFeatureRenderer.class)
abstract class ItemDrawMixin {
	@Inject(method = "prepareMainSubmit", at = @At("HEAD"))
	private void flesh$item(final ItemFeatureRenderer.Submit submit, final CallbackInfo ci) {
		if (Recorder.start(submit, null)) {
			Recorder.item(submit.quads(), submit.pose());
			Recorder.stop();
		}
	}
}
