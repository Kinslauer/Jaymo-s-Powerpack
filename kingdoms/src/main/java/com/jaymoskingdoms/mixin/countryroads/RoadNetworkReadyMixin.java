package com.jaymoskingdoms.mixin.countryroads;

import com.jaymoskingdoms.CountryRoadsReady;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Country Roads' "are the roads near this chunk planned?" never holds up the chunk worker that asks: it is worked out on
 * threads of its own ({@link CountryRoadsReady}) and answered "not yet" meanwhile, so Country Roads can let the chunk go
 * when the server is waiting on it instead of every worker sitting on one slow region until the watchdog stops the server.
 */
@Mixin(targets = "io.github.profetgit.countryroads.plan.RoadNetwork", remap = false)
abstract class RoadNetworkReadyMixin {
	@Shadow
	public abstract boolean plansReady(int chunkX, int chunkZ, int radius);

	@Inject(method = "plansReady(III)Z", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymoskingdoms$notHeldUp(int chunkX, int chunkZ, int radius, CallbackInfoReturnable<Boolean> cir) {
		Boolean known = CountryRoadsReady.ask(this, chunkX, chunkZ, radius, () -> this.plansReady(chunkX, chunkZ, radius));
		if (known != null) {
			cir.setReturnValue(known);
		}
	}
}
