package com.jaymoskingdoms.mixin.icyhorses;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Prevents Icy's Better Horses' bond system from granting bond or stacking speed/jump attribute
 * modifiers on top of Kingdoms' own Bonding and Discipline progression.
 */
@Pseudo
@Mixin(targets = "icy.betterhorses.net.BhHorseTraits", remap = false)
abstract class IcyTraitsMixin {
	@Inject(method = "applyBondAttributes(Lnet/minecraft/world/entity/animal/equine/AbstractHorse;I)V", at = @At("HEAD"), cancellable = true, require = 0)
	private static void jaymoskingdoms$noBondAttributes(CallbackInfo ci) {
		ci.cancel();
	}

	@Inject(method = "grantBond(Licy/betterhorses/net/IHorseData;I)V", at = @At("HEAD"), cancellable = true, require = 0)
	private static void jaymoskingdoms$noBondGrant(CallbackInfo ci) {
		ci.cancel();
	}
}
