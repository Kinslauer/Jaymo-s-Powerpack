package com.jaymoskitchen.pw.client.mixin;

import com.jaymoskitchen.pw.client.DrawnPoses;
import com.jaymoskitchen.pw.client.combat.CombatPoses;
import com.jaymoskitchen.pw.client.combat.StepStance;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The renderer animates its model once more just before the render layers (LivingEntityRenderer.submit), and the held
 * item's layer places the weapon from the arm as it stands then: the combat's poses go on here too, not only when the
 * model is finally drawn, so the weapon stays in the hand that swings it (CombatPoses; Reason's
 * PoseLayersLivingEntityRendererMixin).
 */
@Mixin(LivingEntityRenderer.class)
abstract class PoseLayersLivingEntityRendererMixin {
	@Shadow
	protected EntityModel<?> model;

	@Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;"
		+ "Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/EntityModel;setupAnim(Ljava/lang/Object;)V", shift = At.Shift.AFTER))
	private void jaymoskitchen$poseForLayers(LivingEntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera,
		CallbackInfo ci) {
		DrawnPoses.seated(this.model, state);
		CombatPoses.apply(this.model, state);
		CombatPoses.over(this.model, state, true);
		StepStance.layers(this.model, state, poseStack, camera);
		// (and what a runner, a climber or one that rolls holds or wears goes with them too)
		DrawnPoses.moving(this.model, state);
		// (a body held in a hit-stop holds its weapon where its hand is kept)
		com.jaymoskitchen.pw.client.HitStopClient.applyModel(this.model, state);
	}
}
