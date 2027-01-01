package com.jaymospowers.client.mixin;

import com.jaymospowers.client.fight.PoseGuard;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * After every pose of ours (by this priority), and before lost limbs (2000), scenes (2600) and Kitchen's own (3000): the change
 * from the last pose eased, and the arms clear of the body ({@link PoseGuard}).
 */
@Mixin(value = ModelFeatureRenderer.class, priority = 1900)
abstract class PoseGuardModelFeatureRendererMixin {
	@Inject(method = "prepareModel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/Model;setupAnim(Ljava/lang/Object;)V",
		shift = At.Shift.AFTER))
	private void jaymospowers$guardPose(ModelFeatureRenderer.Submit<?> submit, CallbackInfo ci) {
		PoseGuard.draw(submit.model(), submit.state());
	}
}
