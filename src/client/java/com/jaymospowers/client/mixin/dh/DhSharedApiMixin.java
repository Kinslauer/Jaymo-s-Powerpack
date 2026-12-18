package com.jaymospowers.client.mixin.dh;

import com.jaymospowers.client.LowEndMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Distant Horizons froze the game for 1 to 26 seconds on every leave (Andy's Prism logs, Dec 12 to 18; Jaymo's stall
 * watch): {@code SharedApi.setDhWorld} waits for its worker threads to finish their queued work, then calls
 * {@code System.gc()}, which with ZGC makes the game wait for a whole collection. Andy's optimization pick: keep Distant
 * Horizons, and while low-end mode hides it, stop it working in the background.
 * <ul>
 * <li>While low-end mode is on, chunks loading round the player are no longer turned into far terrain
 * ({@code applyChunkUpdate} skipped), so its workers have nothing queued and its database nothing to write on leave.
 * Chunks seen while it was on simply aren't in its far terrain later.</li>
 * <li>The forced collection on leave is skipped always: memory is freed by the next ordinary collection anyway.</li>
 * </ul>
 * Distant Horizons is looked up by name ({@code required: false}), so the game runs without it.
 */
@Mixin(targets = "com.seibel.distanthorizons.core.api.internal.SharedApi", remap = false)
public abstract class DhSharedApiMixin {
	@Inject(method = "applyChunkUpdate", at = @At("HEAD"), cancellable = true, remap = false)
	private void jaymospowers$noFarTerrainWhileHidden(CallbackInfo ci) {
		if (LowEndMode.on()) {
			ci.cancel();
		}
	}

	@Redirect(method = "setDhWorld", at = @At(value = "INVOKE", target = "Ljava/lang/System;gc()V"), remap = false)
	private static void jaymospowers$noForcedCollection() {
	}
}
