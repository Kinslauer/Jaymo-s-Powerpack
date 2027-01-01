package com.jaymospowers.client.mixin;

import com.jaymospowers.client.finisher.ScenePose;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The limbs of a body in a scene ({@link ScenePose}): after every other pose of ours, and before Kitchen's ragdolls (3000). */
@Mixin(value = ModelFeatureRenderer.class, priority = 2600)
abstract class SceneModelFeatureRendererMixin {
	@Inject(method = "prepareModel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/Model;setupAnim(Ljava/lang/Object;)V",
		shift = At.Shift.AFTER))
	private void jaymospowers$sceneLimbs(ModelFeatureRenderer.Submit<?> submit, CallbackInfo ci) {
		ScenePose.applyModel(submit.model(), submit.state());
	}
}
