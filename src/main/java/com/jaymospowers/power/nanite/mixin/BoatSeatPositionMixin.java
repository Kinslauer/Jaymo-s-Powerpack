package com.jaymospowers.power.nanite.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A friend riding in your boat form (see BoatRide) sits in the back of it, not on your head. */
@Mixin(LivingEntity.class)
public abstract class BoatSeatPositionMixin {
	@Inject(method = "getPassengerRidingPosition", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$boatSeat(final Entity passenger, final CallbackInfoReturnable<Vec3> cir) {
		if ((Object) this instanceof Player boat && com.jaymospowers.power.nanite.server.BoatRide.boat(boat)) {
			cir.setReturnValue(com.jaymospowers.power.nanite.server.BoatRide.seat(boat));
		}
	}
}
