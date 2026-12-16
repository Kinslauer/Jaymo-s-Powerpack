package com.jaymoskingdoms.client.mixin.mca;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.UvMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Wrap the vanilla call first so MCA's outer wrapper can submit its own arm and sleeve.
 * Its fallback while the appearance loads would otherwise flash the downloaded skin. */
@Mixin(value = AvatarRenderer.class, priority = 2000)
abstract class McaVanillaHandMixin {
	@WrapOperation(method = "renderHand", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitModelPart(Lnet/minecraft/client/model/geom/ModelPart;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IILnet/minecraft/client/renderer/texture/UvMapping;)V"))
	private void jaymoskingdoms$skipVanillaArm(SubmitNodeCollector collector, ModelPart arm, PoseStack pose, RenderType type,
		int light, int overlay, UvMapping uv, Operation<Void> vanilla) {
		// Only the fallback reaches this call. Leave the other hand layers running.
	}
}
