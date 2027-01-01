package com.jaymospowers.client.mixin.tacz;

import com.jaymospowers.client.armory.TwinGunsClient;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** A pistol in each hand is never looked down, so the crosshair stays while you sneak to steady them ({@link TwinGunsClient#unsighted}). */
@Pseudo
@Mixin(targets = "com.tacz.guns.client.event.RenderCrosshairEvent", remap = false)
abstract class TaczTwinCrosshairMixin {
	@ModifyExpressionValue(method = "lambda$onRenderOverlay$0", require = 0,
		at = @At(value = "INVOKE", target = "Lcom/tacz/guns/api/client/gameplay/IClientPlayerGunOperator;getClientAimingProgress(F)F"))
	private static float jaymospowers$unsighted(float progress) {
		return TwinGunsClient.unsighted() ? 0.0F : progress;
	}
}
