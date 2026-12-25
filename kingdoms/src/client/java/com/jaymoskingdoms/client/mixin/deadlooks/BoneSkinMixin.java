package com.jaymoskingdoms.client.mixin.deadlooks;

import com.jaymoskingdoms.client.BoneBodyLayer;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A Cavegrown's bones are crusted and Ragbones' still wet ({@link BoneBodyLayer#skin}): given where the body's texture is
 * asked for, for every kind of skeleton at once, and before Jaymo's Kitchen paints rot and wounds on it.
 */
@Mixin(LivingEntityRenderer.class)
abstract class BoneSkinMixin {
	@WrapOperation(
		method = "getRenderType(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;ZZZ)Lnet/minecraft/client/renderer/rendertype/RenderType;",
		at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;getTextureLocation(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;)Lnet/minecraft/resources/Identifier;"))
	private Identifier jaymoskingdoms$boneSkin(LivingEntityRenderer<?, ?, ?> renderer, LivingEntityRenderState state, Operation<Identifier> original) {
		Identifier skin = BoneBodyLayer.skin(state);
		return skin == null ? original.call(renderer, state) : skin;
	}
}
