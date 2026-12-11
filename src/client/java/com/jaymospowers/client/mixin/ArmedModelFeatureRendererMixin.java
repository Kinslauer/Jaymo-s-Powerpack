package com.jaymospowers.client.mixin;

import com.jaymospowers.client.combat.ArmedPose;
import com.jaymospowers.client.combat.ParryPose;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Right after a model animates: the grapple's reaching hands (see GrapplePose), a weapon's guard on its line, else the armed stance (see ParryPose, ArmedPose), and over it a blow's flinch (HitReactionsClient#applyOverStance). */
@Mixin(ModelFeatureRenderer.class)
abstract class ArmedModelFeatureRendererMixin {
	@Inject(method = "prepareModel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/Model;setupAnim(Ljava/lang/Object;)V",
		shift = At.Shift.AFTER))
	private void jaymospowers$armedPose(ModelFeatureRenderer.Submit<?> submit, CallbackInfo ci) {
		com.jaymospowers.client.combat.GrapplePose.applyModel(submit.model(), submit.state());
		ParryPose.applyModel(submit.model(), submit.state());
		ArmedPose.applyModel(submit.model(), submit.state());
		com.jaymospowers.client.combat.AttentionPose.applyModel(submit.model(), submit.state());
		// over a stance, a blow's flinch (a poise twitch) and a reflex block still show (HitReactionsClient)
		com.jaymospowers.client.HitReactionsClient.applyOverStance(submit.model(), submit.state());
		// a limb hanging by a strip does nothing it's told, whatever the pose
		com.jaymospowers.client.wounds.HangingLimbPose.applyModel(submit.model(), submit.state());
	}
}
