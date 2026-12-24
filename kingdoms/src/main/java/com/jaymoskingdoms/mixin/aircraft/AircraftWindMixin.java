package com.jaymoskingdoms.mixin.aircraft;

import com.jaymoskingdoms.AircraftWinds;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Immersive Aircraft's aircraft in our wind ({@link AircraftWinds}): its wobble by our wind's strength, its drift along our wind. */
@Mixin(targets = "immersive_aircraft.entity.AircraftEntity")
abstract class AircraftWindMixin {
	@ModifyReturnValue(method = "getWindStrength", at = @At("RETURN"))
	private float jaymoskingdoms$ourWind(float original) {
		return AircraftWinds.turbulence((Entity) (Object) this);
	}

	/** Its drift, the last push of its flight (only in the air, never landed or afloat): along our wind of its height. */
	@ModifyArg(method = "updateVelocity", at = @At(value = "INVOKE",
		target = "Limmersive_aircraft/entity/AircraftEntity;setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V", ordinal = 1))
	private Vec3 jaymoskingdoms$drift(Vec3 movement) {
		return movement.add(AircraftWinds.push((Entity) (Object) this));
	}
}
