package com.jaymoskingdoms.mixin.countryroads;

import com.jaymoskingdoms.RoadPool;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Country Roads only plans ({@link RoadPool#PLAN_ONLY}): it no longer plans ahead of where players are heading
 * ({@code prefetch}), since nothing it plans there is painted. A road is planned when a King's Road asks for it
 * ({@code CountryRoadsLink}), on Country Roads' own threads, so the Deck's cores are left to the chunks.
 */
@Mixin(targets = "io.github.profetgit.countryroads.plan.RoadNetwork", remap = false)
abstract class RoadNetworkPrefetchMixin {
	@Inject(method = "prefetch", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymoskingdoms$noPrefetch(List<double[]> heading, CallbackInfo ci) {
		if (RoadPool.PLAN_ONLY) {
			ci.cancel();
		}
	}
}
