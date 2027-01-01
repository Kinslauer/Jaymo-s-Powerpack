package com.jaymospowers.test.flesh.mixin;

import com.jaymospowers.test.flesh.Recorder;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Test-only: says whose model is being drawn. The paths are read right before the boxes go, after every pose (which may add parts). */
@Mixin(value = ModelFeatureRenderer.class, priority = 9000)
abstract class ModelDrawMixin {
	@Inject(method = "prepareModel", at = @At("HEAD"))
	private void flesh$start(final ModelFeatureRenderer.Submit<?> submit, final CallbackInfo ci) {
		if (Recorder.start(submit, submit.renderType())) {
			Recorder.model(submit.model());
		}
	}

	@Inject(method = "prepareModel", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/model/Model;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
	private void flesh$paths(final ModelFeatureRenderer.Submit<?> submit, final CallbackInfo ci) {
		Recorder.paths(submit.model().root());
	}

	@Inject(method = "prepareModel", at = @At("RETURN"))
	private void flesh$stop(final ModelFeatureRenderer.Submit<?> submit, final CallbackInfo ci) {
		Recorder.stop();
	}
}
