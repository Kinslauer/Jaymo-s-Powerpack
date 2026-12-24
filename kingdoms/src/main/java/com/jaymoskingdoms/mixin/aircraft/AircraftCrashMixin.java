package com.jaymoskingdoms.mixin.aircraft;

import com.jaymoskingdoms.AircraftWrecks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Immersive Aircraft's craft wrecked ({@link AircraftWrecks}): those aboard thrown clear and hurt, and its wreck scattering
 * its parts instead of dropping whole. Only a wreck by force (its {@code applyDamage}'s {@code force}: anything but a
 * player's own hand); a craft taken apart by hand comes back whole as before.
 */
@Mixin(targets = "immersive_aircraft.entity.VehicleEntity")
abstract class AircraftCrashMixin {
	@Inject(method = "applyDamage", at = @At(value = "INVOKE", target = "Limmersive_aircraft/entity/VehicleEntity;discard()V"))
	private void jaymoskingdoms$throwClear(ServerLevel level, float amount, boolean force, CallbackInfo ci) {
		if (force) {
			AircraftWrecks.crash((Entity) (Object) this, level, amount);
		}
	}

	@Inject(method = "applyDamage", at = @At(value = "INVOKE", target = "Limmersive_aircraft/entity/VehicleEntity;drop()V"), cancellable = true)
	private void jaymoskingdoms$salvage(ServerLevel level, float amount, boolean force, CallbackInfo ci) {
		if (force) {
			AircraftWrecks.salvage((Entity) (Object) this, level);
			ci.cancel();
		}
	}
}
