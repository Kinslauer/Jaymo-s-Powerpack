package com.jaymospowers.test.flesh.mixin;

import com.geckolib.cache.model.GeoBone;
import com.geckolib.cache.model.cuboid.CuboidGeoBone;
import com.geckolib.renderer.base.RenderPassInfo;
import com.jaymospowers.test.flesh.Recorder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Test-only: which GeckoLib bone's cubes are drawn now. */
@Mixin(value = CuboidGeoBone.class, remap = false)
abstract class GeoBoneMixin {
	@Inject(method = "render", at = @At("HEAD"))
	private void flesh$bone(final RenderPassInfo<?> info, final PoseStack poseStack, final VertexConsumer buffer, final int light, final int overlay,
		final int color, final CallbackInfo ci) {
		Recorder.bone((GeoBone) (Object) this);
	}
}
