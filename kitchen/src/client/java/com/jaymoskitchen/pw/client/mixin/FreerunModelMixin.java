package com.jaymoskitchen.pw.client.mixin;

import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The freerun poses on a model, in Jaymo's Powers' order: laid right after the model animates (body and armour alike),
 * then the knees and elbows bent last thing before it is drawn, and the straight boxes put back once it is.
 */
@Mixin(ModelFeatureRenderer.class)
abstract class FreerunModelMixin {
	@Inject(method = "prepareModel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/Model;setupAnim(Ljava/lang/Object;)V",
		shift = At.Shift.AFTER))
	private void jaymoskitchen$freerunPoses(ModelFeatureRenderer.Submit<?> submit, CallbackInfo ci) {
		// a swing with the other foot leading: its legs swapped, before anything poses over them (see LeadFoot)
		com.jaymoskitchen.pw.client.combat.LeadFoot.applyModel(submit.model(), submit.state());
		com.jaymoskitchen.pw.client.freerun.BalancePose.applyModel(submit.model(), submit.state());
		com.jaymoskitchen.pw.client.freerun.RunPose.applyModel(submit.model(), submit.state());
		com.jaymoskitchen.pw.client.freerun.UpRunPose.applyModel(submit.model(), submit.state());
		com.jaymoskitchen.pw.client.freerun.moves.RunMovesPose.applyModel(submit.model(), submit.state());
		com.jaymoskitchen.pw.client.power.web.WebWallRunPose.applyModel(submit.model(), submit.state());
		com.jaymoskitchen.pw.client.power.web.WebParkourPose.applyModel(submit.model(), submit.state());
		com.jaymoskitchen.pw.client.stamina.EvadePose.applyModel(submit.model(), submit.state());
		com.jaymoskitchen.pw.client.freerun.WeaponStabPose.applyModel(submit.model(), submit.state());
	}

	@Inject(method = "prepareModel", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/model/Model;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
	private void jaymoskitchen$freerunBends(ModelFeatureRenderer.Submit<?> submit, CallbackInfo ci) {
		// your own body in first person (First-person Model): the top of the torso off, before anything bends what's left
		com.jaymoskitchen.pw.client.FirstPersonTrim.apply(submit.model(), submit.state());
		com.jaymoskitchen.pw.client.power.web.WebParkourPose.bendLimbs(submit.model(), submit.state());
		com.jaymoskitchen.pw.client.power.web.WebWallRunPose.bendLimbs(submit.model(), submit.state());
		com.jaymoskitchen.pw.client.freerun.UpRunPose.bendLimbs(submit.model(), submit.state());
		com.jaymoskitchen.pw.client.freerun.WeaponStabPose.bendLimbs(submit.model(), submit.state());
		// the dodge roll's tuck before the running knees: a roll's bends win
		com.jaymoskitchen.pw.client.stamina.EvadePose.bendLimbs(submit.model(), submit.state());
		com.jaymoskitchen.pw.client.LedgePose.bendLimbs(submit.model(), submit.state());
		com.jaymoskitchen.pw.client.freerun.BarHangPose.bendLimbs(submit.model(), submit.state());
		com.jaymoskitchen.pw.client.freerun.BalancePose.bendLimbs(submit.model(), submit.state());
		com.jaymoskitchen.pw.client.freerun.RunPose.bendLimbs(submit.model(), submit.state());
		com.jaymoskitchen.pw.client.freerun.moves.RunMovesPose.bendLimbs(submit.model(), submit.state());
	}

	@Inject(method = "prepareModel", at = @At("RETURN"))
	private void jaymoskitchen$freerunStraighten(ModelFeatureRenderer.Submit<?> submit, CallbackInfo ci) {
		com.jaymoskitchen.pw.client.KneeBend.restore();
		// after the bends, which may have wrapped the cut boxes
		com.jaymoskitchen.pw.client.FirstPersonTrim.restore();
	}
}
