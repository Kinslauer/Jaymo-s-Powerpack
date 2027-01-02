package com.jaymoskitchen.client.mixin;

import com.jaymoskitchen.client.ragdoll.WideLegs;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The legs of people drawn wider than they are tall, right after the balance has posed them ({@link RagdollModelMixin}). */
@Mixin(value = ModelFeatureRenderer.class, priority = 3050)
abstract class WideLegsMixin {
	@Inject(method = "prepareModel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/Model;setupAnim(Ljava/lang/Object;)V",
		shift = At.Shift.AFTER))
	private void jaymoskitchen$wideLegs(ModelFeatureRenderer.Submit<?> submit, CallbackInfo ci) {
		WideLegs.fit(submit.model(), submit.state(), submit.pose());
	}
}
