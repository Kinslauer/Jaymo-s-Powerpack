package com.jaymospowers.client.mixin;

import com.jaymospowers.client.Gouges;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A box with a chunk taken out of it this draw is drawn with the hole (see Gouges), ahead of the game's drawing and Sodium's. */
@Mixin(value = ModelPart.Cube.class, priority = 900)
abstract class GougeCubeMixin {
	@Inject(method = "compile", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$holed(PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay, int color, CallbackInfo ci) {
		if (Gouges.emit((ModelPart.Cube) (Object) this, pose, buffer, light, overlay, color)) {
			ci.cancel();
		}
	}
}
