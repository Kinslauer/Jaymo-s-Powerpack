package com.jaymospowers.test.flesh.mixin;

import com.geckolib.cache.model.cuboid.GeoCube;
import com.jaymospowers.test.flesh.Recorder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Test-only: records each GeckoLib cube, its own turn still on the stack. */
@Mixin(value = GeoCube.class, remap = false)
abstract class GeoCubeMixin {
	@Inject(method = "render", at = @At("RETURN"))
	private void flesh$cube(final PoseStack poseStack, final VertexConsumer buffer, final int light, final int overlay, final int color, final CallbackInfo ci) {
		Recorder.geo((GeoCube) (Object) this, poseStack);
	}
}
