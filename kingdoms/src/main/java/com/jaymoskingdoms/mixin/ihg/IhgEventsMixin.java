package com.jaymoskingdoms.mixin.ihg;

import de.immersivehairgrowth.events.HairEvents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Immersive Hair Growth's own server events stay off: its growth, its first-join menu, its recipes handed out on joining
 * and its syncing. Our hair grows and is sent instead ({@code HairLooks}); a night's sleep still musses a comb's style.
 */
@Mixin(HairEvents.class)
abstract class IhgEventsMixin {
	@Inject(method = "register", at = @At("HEAD"), cancellable = true)
	private static void jaymoskingdoms$off(CallbackInfo ci) {
		ci.cancel();
	}
}
