package com.jaymoskingdoms.mixin.moogsdata;

import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Moog's Structure Lib (4.1) wraps every chunk's cave carving in a CarverGuard that keeps caves out of its structures,
 * and reads the guard from the WorldGenRegion. CustomChunks' StackedChunkGenerator carves with no region,
 * so the guard threw on the first chunk and a new world never finished "Preparing level". With no region there are
 * no structure starts to read anyway: no guard, and the carving runs as it always did.
 */
@Pseudo
@Mixin(targets = "com.finndog.moogs_structures.world.structures.CarverGuard", remap = false)
abstract class CarverGuardNoRegionMixin {
	@Inject(method = "of(Lnet/minecraft/server/level/WorldGenRegion;Lnet/minecraft/world/level/chunk/ChunkAccess;)Lcom/finndog/moogs_structures/world/structures/CarverGuard;",
		at = @At("HEAD"), cancellable = true, require = 0)
	private static void jaymoskingdoms$noRegionNoGuard(WorldGenRegion region, ChunkAccess chunk, CallbackInfoReturnable<Object> cir) {
		if (region == null) {
			cir.setReturnValue(null);
		}
	}
}
