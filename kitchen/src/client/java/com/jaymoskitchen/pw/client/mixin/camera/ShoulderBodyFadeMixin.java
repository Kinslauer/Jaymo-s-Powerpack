package com.jaymoskitchen.pw.client.mixin.camera;

import com.jaymoskitchen.pw.client.camera.ShoulderCamera;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Over the shoulder with the view pulled right onto you (a wall behind), your body is drawn see-through, the way the game
 * draws an invisible body you're still allowed to see ({@link ShoulderCamera#fades}).
 */
@Mixin(AvatarRenderer.class)
abstract class ShoulderBodyFadeMixin {
	@Inject(
		method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
		at = @At("TAIL"))
	private void jaymoskitchen$fadeUpClose(Avatar entity, AvatarRenderState state, float partialTicks, CallbackInfo ci) {
		if (ShoulderCamera.fades(entity)) {
			state.isInvisible = true;
			state.isInvisibleToPlayer = false;
		}
	}
}
