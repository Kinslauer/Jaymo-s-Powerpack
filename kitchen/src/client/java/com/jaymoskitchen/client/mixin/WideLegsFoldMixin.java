package com.jaymoskitchen.client.mixin;

import com.jaymoskitchen.client.ragdoll.WideLegs;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Their knees, ahead of the balance's own folds ({@link BalanceFoldsMixin}): the first to fold a limb has it. */
@Mixin(value = ModelFeatureRenderer.class, priority = 450)
abstract class WideLegsFoldMixin {
	@Inject(method = "prepareModel", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/model/Model;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
	private void jaymoskitchen$wideKnees(ModelFeatureRenderer.Submit<?> submit, CallbackInfo ci) {
		WideLegs.fold(submit.model(), submit.state(), submit.pose());
	}
}
