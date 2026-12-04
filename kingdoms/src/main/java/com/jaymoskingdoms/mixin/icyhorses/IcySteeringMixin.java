package com.jaymoskingdoms.mixin.icyhorses;

import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Leaves ridden free-look steering to Kingdoms' FreeReinClient and Bonding turning rules.
 */
@Pseudo
@Mixin(targets = "icy.betterhorses.net.BhHorseSteering", remap = false)
abstract class IcySteeringMixin {
	@Inject(method = "riddenRotation(Lnet/minecraft/world/entity/animal/equine/AbstractHorse;Licy/betterhorses/net/IHorseData;Lnet/minecraft/world/entity/player/Player;)Lnet/minecraft/world/phys/Vec2;",
		at = @At("HEAD"), cancellable = true, require = 0)
	private static void jaymoskingdoms$noIcyFreeLook(CallbackInfoReturnable<Vec2> cir) {
		cir.setReturnValue(null);
	}
}
