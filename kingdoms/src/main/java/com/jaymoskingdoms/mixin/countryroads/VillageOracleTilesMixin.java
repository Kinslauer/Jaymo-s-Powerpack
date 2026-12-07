package com.jaymoskingdoms.mixin.countryroads;

import com.jaymoskingdoms.CountryRoadsVillageTiles;
import io.github.profetgit.countryroads.world.VillageOracle;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Country Roads' big village searches are answered from tiles each looked through once ({@link CountryRoadsVillageTiles}),
 * the same villages in the same order, instead of every village spot being looked up again for every pair of villages.
 */
@Mixin(targets = "io.github.profetgit.countryroads.world.VillageOracle", remap = false)
abstract class VillageOracleTilesMixin {
	/** This oracle's tiles' villages, by packed tile position. */
	@Unique
	private final ConcurrentHashMap<Long, List<VillageOracle.Village>> jaymoskingdoms$tiles = new ConcurrentHashMap<>();

	@Inject(method = "find", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymoskingdoms$fromTiles(int minCx, int minCz, int maxCx, int maxCz,
		CallbackInfoReturnable<List<VillageOracle.Village>> cir) {
		if (CountryRoadsVillageTiles.tiled(minCx, minCz, maxCx, maxCz)) {
			cir.setReturnValue(CountryRoadsVillageTiles.find((VillageOracle)(Object)this, this.jaymoskingdoms$tiles,
				minCx, minCz, maxCx, maxCz));
		}
	}
}
