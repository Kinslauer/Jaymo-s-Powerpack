package com.jaymoskitchen.client.mixin;

import com.jaymoskitchen.client.ragdoll.BalanceDraw;
import com.jaymoskitchen.client.ragdoll.RisePose;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The knees and elbows of a body catching its balance or getting up, folded as its model is drawn. Its priority is under the default so
 * it runs before the other poses' folds: the first to fold a limb has it.
 */
@Mixin(value = ModelFeatureRenderer.class, priority = 500)
abstract class BalanceFoldsMixin {
	@Inject(method = "prepareModel", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/model/Model;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
	private void jaymoskitchen$balanceFolds(ModelFeatureRenderer.Submit<?> submit, CallbackInfo ci) {
		BalanceDraw.fold(submit.model(), submit.state());
		RisePose.fold(submit.model(), submit.state());
	}
}
