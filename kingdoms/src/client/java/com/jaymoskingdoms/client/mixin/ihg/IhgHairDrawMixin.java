package com.jaymoskingdoms.client.mixin.ihg;

import com.jaymoskingdoms.client.hair.IhgHair;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Right after a model is drawn, posed as the draw left it: if it is one of {@link IhgHair}'s hair carriers, Immersive Hair
 * Growth's 3D hair goes on its head (so the hair follows every pose laid on the head as it is drawn, not just the first).
 */
@Mixin(ModelFeatureRenderer.class)
abstract class IhgHairDrawMixin {
	@Shadow
	@Final
	private PoseStack poseStack;

	@Inject(method = "prepareModel", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/model/Model;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V",
		shift = At.Shift.AFTER))
	private void jaymoskingdoms$ihgHair(ModelFeatureRenderer.Submit<?> submit, CallbackInfo ci, @Local VertexConsumer buffer) {
		IhgHair.drawPosed(submit.model(), submit.state(), this.poseStack, buffer, submit.lightCoords());
	}
}
