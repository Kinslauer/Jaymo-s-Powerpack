package com.jaymoskingdoms.mixin.countryroads;

import com.jaymoskingdoms.RoadPool;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Country Roads only plans ({@link RoadPool#PLAN_ONLY}): every chunk is made as Country Roads makes one on a Distant
 * Horizons thread. Its features begin with no road masks (so nothing is painted), its chunk step isn't held for them
 * ({@code ChunkGateMixin}'s gate), and its structure starts get no wayside camp. No chunk worker waits on a road plan.
 * Its roads are built by the realms' crews instead (Roads, docs/RoadBuilders-Plan.md).
 */
@Mixin(targets = "io.github.profetgit.countryroads.gen.GenContext", remap = false)
abstract class GenContextPlanOnlyMixin {
	@Inject(method = "skipRoads", at = @At("HEAD"), cancellable = true, require = 0)
	private static void jaymoskingdoms$planOnly(CallbackInfoReturnable<Boolean> cir) {
		if (RoadPool.PLAN_ONLY) {
			cir.setReturnValue(true);
		}
	}
}
