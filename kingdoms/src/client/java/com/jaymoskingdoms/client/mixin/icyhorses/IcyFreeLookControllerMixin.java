package com.jaymoskingdoms.client.mixin.icyhorses;

import net.minecraft.world.entity.animal.equine.AbstractHorse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps Icy's free-look controller inert so Kingdoms' FreeReinClient owns third-person free rein.
 */
@Pseudo
@Mixin(targets = "icy.betterhorses.net.client.HorseFreeLookController", remap = false)
abstract class IcyFreeLookControllerMixin {
	@Inject(method = "tick(Lnet/minecraft/world/entity/animal/equine/AbstractHorse;)V", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymoskingdoms$noFreeLook(AbstractHorse horse, CallbackInfo ci) {
		ci.cancel();
	}
}
