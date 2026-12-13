package com.jaymospowers.client.mixin;

import com.jaymospowers.client.implant.EyepieceClient;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The brass eyepiece's marks: foes outlined red, anyone else fighting amber, on your screen alone (EyepieceClient). */
@Mixin(EntityRenderer.class)
abstract class EyepieceOutlineMixin {
	@Inject(
		method = "extractRenderState(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/entity/state/EntityRenderState;F)V",
		at = @At("TAIL"))
	private void jaymospowers$eyepieceMark(Entity entity, EntityRenderState state, float partialTicks, CallbackInfo ci) {
		int color = EyepieceClient.mark(entity);
		if (color != 0) {
			state.outlineColor = 0xFF000000 | color;
		}
	}
}
