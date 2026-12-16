package com.jaymoskingdoms.client.mixin.mca;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.world.entity.EntityTypes;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Suppress the base player pass after camera mods choose their render type, even while MCA data is arriving.
 * MCA draws the body in layers. Keep those layers and the separate equipment submissions. */
@Mixin(LivingEntityRenderer.class)
abstract class McaShoulderSurfingBodyMixin {
	@ModifyExpressionValue(
		method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;getRenderType(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;ZZZ)Lnet/minecraft/client/renderer/rendertype/RenderType;"))
	private @Nullable RenderType jaymoskingdoms$noBodyUnderMca(@Nullable RenderType type, LivingEntityRenderState state) {
		return state.entityType == EntityTypes.PLAYER ? null : type;
	}
}
