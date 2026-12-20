package com.jaymoskingdoms.mixin.signpost;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Signpost (Gollorum, GPL-3.0-only; shipped unchanged) checks a waystone is still standing before it lets a sign point
 * to it: it looks for the stone's block entity, which loads the stone's chunk, however far away. A new village post picks
 * the villages it points to that way, one waystone after another, on the server thread: 3.4 s on the Deck as a player
 * rode into new land (2026-12-20).
 * <p>
 * A waystone in a chunk that isn't loaded is taken to be still there, as Signpost's library already says it is, and isn't
 * marked as checked, so Signpost looks again once its chunk is loaded. Only a stone whose chunk is loaded is ever found
 * gone and taken off the library, as before.
 */
@Mixin(targets = "gollorum.signpost.WaystoneLibrary", remap = false)
abstract class WaystoneCheckLoadedMixin {
	@Inject(method = "checkEntity", at = @At("HEAD"), cancellable = true, require = 0)
	private static void jaymoskingdoms$onlyLoaded(ServerLevel level, BlockPos pos, java.util.Map<BlockPos, Long> checked,
		CallbackInfoReturnable<Boolean> cir) {
		if (level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ())) == null) {
			cir.setReturnValue(true);
		}
	}
}
