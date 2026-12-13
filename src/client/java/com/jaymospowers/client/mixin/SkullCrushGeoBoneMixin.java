package com.jaymospowers.client.mixin;

import com.geckolib.cache.model.cuboid.CuboidGeoBone;
import com.geckolib.renderer.base.RenderPassInfo;
import com.jaymospowers.client.SkullCrushGeo;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A GeckoLib mob's crushed head is drawn crushed (see SkullCrushGeo), in place of GeckoLib drawing the head bone's cubes. */
@Mixin(value = CuboidGeoBone.class, remap = false)
abstract class SkullCrushGeoBoneMixin {
	@Inject(method = "render(Lcom/geckolib/renderer/base/RenderPassInfo;Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V",
		at = @At("HEAD"), cancellable = true)
	private void jaymospowers$crushedHead(RenderPassInfo<?> info, PoseStack poseStack, VertexConsumer buffer, int light, int overlay, int color,
		CallbackInfo ci) {
		if (SkullCrushGeo.render((CuboidGeoBone) (Object) this, info, poseStack, buffer, light, overlay, color)) {
			ci.cancel();
		}
	}
}
