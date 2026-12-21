package com.jaymoskitchen.client.mixin;

import com.jaymoskitchen.client.gore.torn.TornDraw;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A lost limb's box draws its torn stump this draw (see TornDraw), ahead of the game's drawing and Sodium's. */
@Mixin(value = ModelPart.Cube.class, priority = 900)
abstract class TornCubeMixin {
	@Inject(method = "compile", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$torn(PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay, int color, CallbackInfo ci) {
		if (TornDraw.emit((ModelPart.Cube) (Object) this, pose, buffer, light, overlay, color)) {
			ci.cancel();
		}
	}
}
