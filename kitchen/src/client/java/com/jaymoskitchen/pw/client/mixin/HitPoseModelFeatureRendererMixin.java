package com.jaymoskitchen.pw.client.mixin;

import com.jaymoskitchen.pw.client.combat.CombatPoses;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Right after a model animates, and after the stances: what comes over them ({@link CombatPoses#over}). */
@Mixin(ModelFeatureRenderer.class)
abstract class HitPoseModelFeatureRendererMixin {
	@Inject(method = "prepareModel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/Model;setupAnim(Ljava/lang/Object;)V",
		shift = At.Shift.AFTER))
	private void jaymoskitchen$hitPose(ModelFeatureRenderer.Submit<?> submit, CallbackInfo ci) {
		CombatPoses.over(submit.model(), submit.state(), false);
		com.jaymoskitchen.pw.client.combat.StepStance.draw(submit.model(), submit.state());
	}

	@Inject(method = "prepareModel", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/model/Model;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
	private void jaymoskitchen$hitFolds(ModelFeatureRenderer.Submit<?> submit, CallbackInfo ci) {
		com.jaymoskitchen.pw.client.combat.StepStance.fold(submit.model(), submit.state());
		com.jaymoskitchen.pw.client.combat.BashPose.fold(submit.model(), submit.state());
		com.jaymoskitchen.pw.client.finisher.FinisherPose.fold(submit.model(), submit.state());
	}
}
