package com.jaymospowers.client.mixin;

import com.jaymospowers.client.mutation.TwoHeadLayer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A two-headed zombie's second head and where it looks, onto its render state ({@link TwoHeadLayer}). */
@Mixin(LivingEntityRenderer.class)
abstract class TwoHeadExtractMixin {
	@Inject(
		method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
		at = @At("TAIL"))
	private void jaymospowers$twoHeads(LivingEntity entity, LivingEntityRenderState state, float partialTicks, CallbackInfo ci) {
		TwoHeadLayer.extract(entity, state, partialTicks);
	}
}
