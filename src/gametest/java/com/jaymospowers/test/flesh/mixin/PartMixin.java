package com.jaymospowers.test.flesh.mixin;

import com.jaymospowers.test.flesh.Recorder;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Test-only: records each vanilla box as its part sends it to the buffer. */
@Mixin(ModelPart.class)
abstract class PartMixin {
	@WrapOperation(method = "compile", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/geom/ModelPart$Cube;compile("
		+ "Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
	private void flesh$box(final ModelPart.Cube cube, final PoseStack.Pose pose, final VertexConsumer buffer, final int light, final int overlay,
		final int color, final Operation<Void> original) {
		// (Kitchen's second pass for torn ends, by its overlay, draws no boxes)
		if (overlay == 0x7EED7EED) {
			original.call(cube, pose, buffer, light, overlay, color);
			return;
		}
		final VertexConsumer to = Recorder.listen(cube, buffer);
		original.call(cube, pose, to, light, overlay, color);
		Recorder.part((ModelPart) (Object) this, cube, pose, to);
	}
}
