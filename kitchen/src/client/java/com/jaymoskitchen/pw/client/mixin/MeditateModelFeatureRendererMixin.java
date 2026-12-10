package com.jaymoskitchen.pw.client.mixin;

import com.jaymoskitchen.pw.client.MeditatePose;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Right after a model animates: a sitter sits or a shadowboxer throws (see MeditatePose, ShadowArtsPose) and an emote
 * plays (EmotePose); right before it's drawn, a sitter's knees are bent (put back by FreerunModelMixin's KneeBend.restore).
 */
@Mixin(ModelFeatureRenderer.class)
abstract class MeditateModelFeatureRendererMixin {
	@Inject(method = "prepareModel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/Model;setupAnim(Ljava/lang/Object;)V",
		shift = At.Shift.AFTER))
	private void jaymoskitchen$meditateLimbs(ModelFeatureRenderer.Submit<?> submit, CallbackInfo ci) {
		MeditatePose.applyModel(submit.model(), submit.state());
		com.jaymoskitchen.pw.client.ShadowArtsPose.applyModel(submit.model(), submit.state());
		com.jaymoskitchen.pw.client.EmotePose.applyModel(submit.model(), submit.state());
	}

	@Inject(method = "prepareModel", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/model/Model;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
	private void jaymoskitchen$sitterKnees(ModelFeatureRenderer.Submit<?> submit, CallbackInfo ci) {
		MeditatePose.bendKnees(submit.model(), submit.state());
	}
}
