package com.jaymospowers.client.mixin.emf;

import com.jaymospowers.client.Gouges;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Entity Model Features' own boxes (Fresh Animations' rebuilt bodies) draw themselves: they get their holes here (see Gouges). */
@Pseudo
@Mixin(targets = "traben.entity_model_features.models.parts.EMFModelPartCustom$EMFCube", remap = false)
abstract class GougeEmfCubeMixin {
	@Inject(method = "compile", at = @At("HEAD"), cancellable = true, remap = false)
	private void jaymospowers$holed(PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay, int color, CallbackInfo ci) {
		if (Gouges.emit((ModelPart.Cube) (Object) this, pose, buffer, light, overlay, color)) {
			ci.cancel();
		}
	}
}
