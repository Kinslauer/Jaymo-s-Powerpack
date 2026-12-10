package com.jaymoskitchen.client.rest.mixin;

import com.jaymoskitchen.client.rest.CuddlePose;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Right after a model animates: the limbs of two asleep in one bed, or of one alone on the floor ({@link CuddlePose}). */
@Mixin(ModelFeatureRenderer.class)
abstract class CuddleModelMixin {
	@Inject(method = "prepareModel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/Model;setupAnim(Ljava/lang/Object;)V",
		shift = At.Shift.AFTER))
	private void jaymoskitchen$cuddleLimbs(ModelFeatureRenderer.Submit<?> submit, CallbackInfo ci) {
		CuddlePose.apply(submit.model(), submit.state());
	}
}
