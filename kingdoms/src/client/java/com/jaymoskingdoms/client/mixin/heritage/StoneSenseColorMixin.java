package com.jaymoskingdoms.client.mixin.heritage;

import com.jaymoskingdoms.client.StoneSenseClient;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A Stoneborn's Seismic Sense outlines what it felt in its colour: red the hostile, green the rest, orange players ({@link StoneSenseClient}); those picked with a marshal's staff in a muted gold. */
@Mixin(LivingEntityRenderer.class)
abstract class StoneSenseColorMixin {
	@Inject(
		method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
		at = @At("TAIL"))
	private void jaymoskingdoms$stoneSenseColor(LivingEntity entity, LivingEntityRenderState state, float partialTicks, CallbackInfo ci) {
		int colour = StoneSenseClient.colour(entity);
		if (colour < 0) {
			// (those picked with a marshal's staff, outlined faintly in a muted gold: MarshalStaffClient)
			colour = com.jaymoskingdoms.client.MarshalStaffClient.colour(entity);
		}
		if (colour >= 0 && state.outlineColor != 0 && !entity.isCurrentlyGlowing()) {
			state.outlineColor = 0xFF000000 | colour;
		}
	}
}
