package com.jaymospowers.test.flesh.mixin;

import com.jaymospowers.test.flesh.ScytheMesh;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Test-only: the Suit of Death, cube by cube and by the limb it's on, as the mod writes it down to be drawn. Nothing without that mod. */
@Pseudo
@Mixin(targets = "com.wope.armorrebalance.core.client.ArmorModel", remap = false)
abstract class ScytheSuitMixin {
	@Inject(method = "worn", at = @At("HEAD"))
	private static void flesh$piece(@Coerce final Object mesh, final HumanoidModel<?> model, @Coerce final Object who, final float time, final boolean glow,
		final PoseStack pose, final VertexConsumer buffer, final int light, final CallbackInfo ci) {
		ScytheMesh.suit(mesh);
	}

	@Inject(method = "draw", at = @At("HEAD"))
	private static void flesh$bone(@Coerce final Object bone, final ModelPart part, @Coerce final Object bend, final Matrix4f before, final boolean glow,
		final PoseStack pose, final VertexConsumer buffer, final int light, final CallbackInfo ci) {
		if (!glow) {
			ScytheMesh.worn(bone, part, bend, before, pose);
		}
	}
}
