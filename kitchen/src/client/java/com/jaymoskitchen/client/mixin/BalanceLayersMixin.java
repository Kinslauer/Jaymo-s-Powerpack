package com.jaymoskitchen.client.mixin;

import com.jaymoskitchen.client.ragdoll.BalanceDraw;
import com.jaymoskitchen.client.ragdoll.PoseGuard;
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
 * The renderer animates its model once more just before its layers, and what a hand holds is placed from the arm as it
 * stands then: a body catching its balance is posed here too, after every other pose, as it is when it's drawn
 * ({@link RagdollModelMixin}).
 */
@Mixin(value = LivingEntityRenderer.class, priority = 3000)
abstract class BalanceLayersMixin {
	@Shadow
	protected EntityModel<?> model;

	@Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;"
		+ "Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/EntityModel;setupAnim(Ljava/lang/Object;)V", shift = At.Shift.AFTER))
	private void jaymoskitchen$balanceForLayers(LivingEntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector,
		CameraRenderState camera, CallbackInfo ci) {
		try {
			BalanceDraw.apply(this.model, state);
		} catch (RuntimeException | LinkageError e) {
			PoseGuard.posed(e, this.model, state);
		}
	}
}
