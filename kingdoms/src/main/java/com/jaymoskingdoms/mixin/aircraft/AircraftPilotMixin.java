package com.jaymoskingdoms.mixin.aircraft;

import com.jaymoskingdoms.AircraftFlights;
import java.util.Set;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Folk flying Immersive Aircraft's craft ({@link AircraftFlights}). His pilot code sets the controls only for a player
 * on this machine and zeroes them for anyone else every tick: right after, a pilot of ours has them set by
 * {@link AircraftFlights#steer}. And he seats every mob as a passenger: a pilot of ours takes the pilot's seat.
 */
@Mixin(targets = "immersive_aircraft.entity.VehicleEntity")
abstract class AircraftPilotMixin {
	@Shadow
	public abstract void setInputs(float x, float y, float z);

	@Inject(method = "tickPilot", at = @At("TAIL"))
	private void jaymoskingdoms$autopilot(CallbackInfo ci) {
		Entity self = (Entity) (Object) this;
		if (self.level() instanceof ServerLevel level) {
			float[] controls = AircraftFlights.steer(level, self);
			if (controls != null) {
				this.setInputs(controls[0], controls[1], controls[2]);
			}
		}
	}

	@Inject(method = "findFreeSeat", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$pilotSeat(Entity passenger, Set<Integer> taken, CallbackInfoReturnable<Integer> cir) {
		if (AircraftFlights.pilot(passenger) && !taken.contains(0)) {
			cir.setReturnValue(0);
		}
	}
}
