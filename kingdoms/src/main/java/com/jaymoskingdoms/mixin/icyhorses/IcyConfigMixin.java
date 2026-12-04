package com.jaymoskingdoms.mixin.icyhorses;

import com.jaymoskingdoms.equestrian.IcysHorses;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Re-applies Kingdoms' Icy's Better Horses feature preset after Icy loads its config, keeping only
 * two-player riding, first-person fade, hoof dust, leaf passthrough, and carts enabled.
 */
@Pseudo
@Mixin(targets = "icy.betterhorses.net.BhConfig", remap = false)
abstract class IcyConfigMixin {
	@Inject(method = "load()V", at = @At("TAIL"), require = 0)
	private static void jaymoskingdoms$enforcePreset(CallbackInfo ci) {
		IcysHorses.configure();
	}
}
