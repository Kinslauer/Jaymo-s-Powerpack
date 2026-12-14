package com.jaymoskingdoms.client.mixin.mca;

import com.jaymoskingdoms.client.FigureDrawLog;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Right before a model is drawn, as it will be drawn: if it's on the creator's figure, into the log ({@link FigureDrawLog}). */
@Mixin(ModelFeatureRenderer.class)
abstract class McaFigureDrawLogMixin {
	@Inject(method = "prepareModel", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/model/Model;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
	private void jaymoskingdoms$figureDrawLog(ModelFeatureRenderer.Submit<?> submit, CallbackInfo ci) {
		FigureDrawLog.seen(submit.model(), submit.state(), submit.tintedColor());
	}
}
