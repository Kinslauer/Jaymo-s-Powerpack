package com.jaymospowers.test.flesh.mixin;

import com.jaymospowers.test.flesh.Recorder;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.feature.CustomFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Test-only: GeckoLib's models and our own meshes are drawn here. */
@Mixin(CustomFeatureRenderer.class)
abstract class FreeDrawMixin {
	@WrapOperation(method = "buildGroup", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/SubmitNodeCollector$CustomGeometryRenderer;"
		+ "render(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lcom/mojang/blaze3d/vertex/VertexConsumer;)V"))
	private void flesh$free(final SubmitNodeCollector.CustomGeometryRenderer drawer, final PoseStack.Pose pose, final VertexConsumer buffer,
		final Operation<Void> original, @Local final CustomFeatureRenderer.Submit submit) {
		if (!Recorder.start(submit, submit.renderType())) {
			original.call(drawer, pose, buffer);
			return;
		}
		final VertexConsumer caught = Recorder.listen(buffer);
		original.call(drawer, pose, caught);
		Recorder.free(caught, pose);
		Recorder.stop();
	}
}
