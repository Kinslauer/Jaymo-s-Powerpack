package com.jaymoskingdoms.client.mixin.icyhorses;

import icy.betterhorses.net.client.HorseGearController;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Keeps Icy's client gear controller inert so Kingdoms' scroll-wheel five-gait system drives riding speed.
 */
@Pseudo
@Mixin(targets = "icy.betterhorses.net.client.HorseGearController", remap = false)
abstract class IcyGearControllerMixin {
	@Inject(method = "shift(Lnet/minecraft/world/entity/animal/equine/AbstractHorse;I)I", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymoskingdoms$noShift(AbstractHorse horse, int delta, CallbackInfoReturnable<Integer> cir) {
		cir.setReturnValue(0);
	}

	@Inject(method = "tick(ZLnet/minecraft/world/entity/animal/equine/AbstractHorse;ZZ)Licy/betterhorses/net/client/HorseGearController$Output;",
		at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymoskingdoms$passThrough(boolean mounted, AbstractHorse horse, boolean forward, boolean back,
		CallbackInfoReturnable<HorseGearController.Output> cir) {
		cir.setReturnValue(HorseGearController.Output.PASS_THROUGH);
	}
}
