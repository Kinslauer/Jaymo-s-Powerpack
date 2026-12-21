package com.jaymoskitchen.client.handicap.mixin;

import com.jaymoskitchen.client.handicap.HopPose;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Right after a model animates, a hopping mob's leg is kept under it (see HopPose). */
@Mixin(ModelFeatureRenderer.class)
abstract class HopModelMixin {
	@Inject(method = "prepareModel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/Model;setupAnim(Ljava/lang/Object;)V",
		shift = At.Shift.AFTER))
	private void jaymoskitchen$hopLeg(ModelFeatureRenderer.Submit<?> submit, CallbackInfo ci) {
		Model<?> model = submit.model();
		HopPose.apply(model, submit.state());
	}
}
