package com.jaymospowers.client.mixin.comboclash;

import com.jaymospowers.client.power.web.FirstPersonCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Combo Clash submits its own skin parts directly, bypassing AvatarRenderer.renderHand.
 * When the camera body supplies the arms, decline that extra draw and let the usual
 * hands pass handle item and power exceptions. This also covers the swing's fade-out.
 */
@Pseudo
@Mixin(targets = "com.comboclash.client.FirstPersonArms", remap = false)
abstract class FirstPersonArmsMixin {
	@Inject(method = "renderHand(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;IF)Z",
		at = @At("HEAD"), cancellable = true)
	private static void jaymospowers$bodyArms(CallbackInfoReturnable<Boolean> cir) {
		if (FirstPersonCompat.bodyShown() && !FirstPersonCompat.vanillaHandsShown()) {
			cir.setReturnValue(false);
		}
	}
}
