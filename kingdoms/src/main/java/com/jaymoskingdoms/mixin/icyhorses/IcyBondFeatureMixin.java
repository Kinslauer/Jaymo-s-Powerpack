package com.jaymoskingdoms.mixin.icyhorses;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Disables Icy's per-horse Bonding feature tick and events so Kingdoms' own Bonding owns trust and training.
 */
@Pseudo
@Mixin(targets = "icy.betterhorses.net.feature.Bonding", remap = false)
abstract class IcyBondFeatureMixin {
	@Inject(method = "tick(Lnet/minecraft/world/entity/animal/equine/AbstractHorse;Licy/betterhorses/net/IHorseData;)V", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymoskingdoms$noTick(CallbackInfo ci) {
		ci.cancel();
	}

	@Inject(method = "startJump(Lnet/minecraft/world/entity/animal/equine/AbstractHorse;I)V", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymoskingdoms$noJumpBond(CallbackInfo ci) {
		ci.cancel();
	}

	@Inject(method = "mountedKill(Lnet/minecraft/world/entity/animal/equine/AbstractHorse;Licy/betterhorses/net/IHorseData;)V", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymoskingdoms$noKillBond(CallbackInfo ci) {
		ci.cancel();
	}

	@Inject(method = "saved(Lnet/minecraft/world/entity/animal/equine/AbstractHorse;Licy/betterhorses/net/IHorseData;)V", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymoskingdoms$noSaveBond(CallbackInfo ci) {
		ci.cancel();
	}

	@Inject(method = "hitByOwner(Licy/betterhorses/net/IHorseData;)V", at = @At("HEAD"), cancellable = true, require = 0)
	private static void jaymoskingdoms$noHitBond(CallbackInfo ci) {
		ci.cancel();
	}
}
