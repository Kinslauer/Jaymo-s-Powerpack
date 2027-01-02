package com.jaymoskitchen.client.mixin;

import com.jaymoskitchen.client.ragdoll.ScytheLimbs;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The Dark Scythe's bends off the limbs our poses have taken: after those poses, by the priority ({@link RagdollModelMixin}). */
@Mixin(value = ModelFeatureRenderer.class, priority = 3100)
abstract class ScytheLimbsMixin {
	@Inject(method = "prepareModel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/Model;setupAnim(Ljava/lang/Object;)V",
		shift = At.Shift.AFTER))
	private void jaymoskitchen$scytheLimbs(ModelFeatureRenderer.Submit<?> submit, CallbackInfo ci) {
		ScytheLimbs.take(submit.model(), submit.state());
	}
}
