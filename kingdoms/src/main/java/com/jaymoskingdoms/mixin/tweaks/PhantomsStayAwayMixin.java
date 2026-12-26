package com.jaymoskingdoms.mixin.tweaks;

import com.jaymoskingdoms.Stacked;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.PhantomSpawner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * No phantoms come for the sleepless in a One Dimension world (Andy's pick, 2026-12-26: "fix cold/snow on high ground, keep phantoms
 * away"). They never did there: the game sends them only to players above the sea's level, which such a world put up in the sky. Now
 * that the level knows its sea ({@link SeaLevelMixin}) they would, so they're turned away.
 */
@Mixin(PhantomSpawner.class)
abstract class PhantomsStayAwayMixin {
	@Inject(method = "tick", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$noPhantoms(ServerLevel level, boolean spawnEnemies, CallbackInfo ci) {
		if (Stacked.overworldBand(level) != null) {
			ci.cancel();
		}
	}
}
