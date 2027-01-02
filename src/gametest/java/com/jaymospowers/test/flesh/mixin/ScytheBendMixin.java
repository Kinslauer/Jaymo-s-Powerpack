package com.jaymospowers.test.flesh.mixin;

import com.jaymospowers.test.flesh.Recorder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Test-only: a limb the Dark Scythe bends is drawn by the mod itself, past {@link PartMixin}. Nothing without that mod. */
@Pseudo
@Mixin(targets = "com.wope.armorrebalance.core.client.Bend", remap = false)
abstract class ScytheBendMixin {
	@Inject(method = "render", at = @At("HEAD"))
	private static void flesh$bent(final ModelPart part, final PoseStack pose, final VertexConsumer buffer, final int light, final int overlay, final int color,
		final float angle, final float joint, final CallbackInfo ci) {
		// (Kitchen's second pass for torn ends, by its overlay, draws no boxes)
		if (overlay != 0x7EED7EED) {
			Recorder.limb(part, pose, angle, joint);
		}
	}
}
