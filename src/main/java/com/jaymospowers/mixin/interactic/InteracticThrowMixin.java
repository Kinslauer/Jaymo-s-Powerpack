package com.jaymospowers.mixin.interactic;

import com.jaymospowers.armory.ChargedThrow;
import interactic.network.DropWithPowerPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Interactic Renewed (MIT; optional, shipped unchanged, nothing of it copied): the drop key was held and let go, and it's
 * about to throw what's in hand on the server's thread. A weapon flies as one instead ({@link ChargedThrow}). The lambda's
 * name is that of the pinned build: check it when the pin moves (if it isn't found, the plain throw stays).
 */
@Pseudo
@Mixin(targets = "interactic.InteracticInit", remap = false)
abstract class InteracticThrowMixin {
	@Inject(method = "lambda$onInitialize$6", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymospowers$throwWeapon(ServerPlayNetworking.Context context, DropWithPowerPayload payload, CallbackInfo ci) {
		if (!payload.dropAll() && ChargedThrow.release(context.player(), payload.power())) {
			ci.cancel();
		}
	}
}
