package com.jaymospowers.mixin.distanthorizons;

import com.jaymospowers.compat.DhBand;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Distant Horizons (LGPL-3.0, shipped unchanged, nothing of it copied) builds its far terrain, height maps and light from
 * a chunk's lowest and highest non-empty heights. In a stacked world those are clipped to the Overworld band (DhBand), so
 * the Aether, the Cloud Sea and the Nether band never become far terrain. Skipped when the mod isn't there.
 */
@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.common.wrappers.chunk.ChunkWrapper", remap = false)
abstract class DhChunkBandMixin {
	@Shadow
	@Final
	private ChunkAccess chunk;

	@Inject(method = "getMinNonEmptyHeight", at = @At("RETURN"), cancellable = true, require = 0)
	private void jaymospowers$bandFloor(CallbackInfoReturnable<Integer> cir) {
		int[] band = DhBand.of(chunk);
		if (band != null && cir.getReturnValueI() < band[0]) {
			cir.setReturnValue(band[0]);
		}
	}

	@Inject(method = "getMaxNonEmptyHeight", at = @At("RETURN"), cancellable = true, require = 0)
	private void jaymospowers$bandCeiling(CallbackInfoReturnable<Integer> cir) {
		int[] band = DhBand.of(chunk);
		if (band != null && cir.getReturnValueI() > band[1] - 1) {
			cir.setReturnValue(band[1] - 1);
		}
	}
}
