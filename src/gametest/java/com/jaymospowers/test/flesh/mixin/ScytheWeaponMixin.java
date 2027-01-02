package com.jaymospowers.test.flesh.mixin;

import com.jaymospowers.test.flesh.ScytheMesh;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Test-only: the scythe, cube by cube, as the mod writes it down to be drawn. Nothing without that mod. */
@Pseudo
@Mixin(targets = "com.wope.armorrebalance.core.client.Mesh", remap = false)
abstract class ScytheWeaponMixin {
	@Inject(method = "draw", at = @At("HEAD"))
	private void flesh$bone(@Coerce final Object bone, final Matrix4f before, final boolean glow, final PoseStack pose, final VertexConsumer buffer, final int light,
		final int overlay, final CallbackInfo ci) {
		if (!glow) {
			ScytheMesh.held(this, bone, before, pose);
		}
	}
}
