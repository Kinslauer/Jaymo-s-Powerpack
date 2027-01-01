package com.jaymospowers.test.flesh.mixin;

import com.jaymospowers.test.flesh.FleshCamera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Test-only: the fixed camera doesn't tilt when the player is hurt. */
@Mixin(GameRenderer.class)
abstract class TiltMixin {
	@Inject(method = "bobHurt", at = @At("HEAD"), cancellable = true)
	private void flesh$still(final CallbackInfo ci) {
		if (FleshCamera.on) {
			ci.cancel();
		}
	}
}
