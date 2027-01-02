package com.jaymoskitchen.client.mixin;

import com.jaymoskitchen.client.ragdoll.ScytheLimbs;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** What is left of the Dark Scythe's bends in limbs the balance and the rise folded nothing of: right after those ({@link BalanceFoldsMixin}). */
@Mixin(value = ModelFeatureRenderer.class, priority = 600)
abstract class ScytheLimbsFoldMixin {
	@Inject(method = "prepareModel", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/model/Model;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
	private void jaymoskitchen$scytheLeft(ModelFeatureRenderer.Submit<?> submit, CallbackInfo ci) {
		ScytheLimbs.rest();
	}
}
