package com.jaymospowers.client.mixin.afkcinematic;

import com.jaymospowers.client.AfkCameraReturn;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Ji AFK Cinematic giving the view back: the shoulder camera starts over from its settled view ({@link AfkCameraReturn}). */
@Mixin(targets = "com.ji.afkcinematic.cinematic.CinematicCameraManager", remap = false)
abstract class AfkCameraReturnMixin {
	@Inject(method = "deactivate", at = @At("TAIL"), remap = false)
	private static void jaymospowers$settleShoulder(CallbackInfo ci) {
		AfkCameraReturn.returned();
	}
}
