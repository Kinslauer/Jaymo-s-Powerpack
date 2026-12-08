package com.jaymoskingdoms.mixin.moogspaths;

import com.jaymoskingdoms.RoadPool;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A village spot that drew Country Roads ({@link RoadPool}) keeps no Moog's Paths village road, so the two never run side
 * by side out of one town. keepsPaths is Moog's Paths' own "does this structure get roads of this network" (asked when
 * it plans, lays and locates), so answering no there leaves the spot as Moog's Paths leaves any spot its chance skips.
 * While the realms' crews build the villages' roads ({@link RoadPool#MOOGS_VILLAGES_BUILT}) every village spot is answered
 * no: chunks it already laid keep their road, and no more is laid.
 */
@Pseudo
@Mixin(targets = "com.finndog.moogs_paths.world.StructureAnchors", remap = false)
abstract class PathsRoadPoolMixin {
	@Inject(method = "keepsPaths", at = @At("HEAD"), cancellable = true, require = 0)
	private static void jaymoskingdoms$countryRoadsVillage(long worldSeed, int structureChunkX, int structureChunkZ, Identifier networkId,
		@org.spongepowered.asm.mixin.injection.Coerce Object network, CallbackInfoReturnable<Boolean> cir) {
		if (RoadPool.villageNetwork(networkId.getPath())
			&& (RoadPool.MOOGS_VILLAGES_BUILT || RoadPool.countryRoads(worldSeed, structureChunkX, structureChunkZ))) {
			cir.setReturnValue(false);
		}
	}
}
