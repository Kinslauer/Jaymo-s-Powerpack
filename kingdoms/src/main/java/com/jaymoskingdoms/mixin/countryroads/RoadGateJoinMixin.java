package com.jaymoskingdoms.mixin.countryroads;

import com.jaymoskingdoms.CountryRoadsJoinWait;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Country Roads clears its "the server waits on this chunk" notes at the end of every tick, as a server-thread wait never
 * outlasts one. A joining player's wait does ({@link CountryRoadsJoinWait}), so while one waits the notes are kept, and
 * Country Roads' two-second let-go can reach them. Waits ended meanwhile end themselves ({@code RoadGate.waitEnd}).
 */
@Mixin(targets = "io.github.profetgit.countryroads.plan.RoadGate", remap = false)
abstract class RoadGateJoinMixin {
	@Inject(method = "tickEnd", at = @At("HEAD"), cancellable = true, require = 0)
	private static void jaymoskingdoms$keepJoinWaits(CallbackInfo ci) {
		if (CountryRoadsJoinWait.holding()) {
			ci.cancel();
		}
	}

	@Inject(method = "serverStarting", at = @At("HEAD"), require = 0)
	private static void jaymoskingdoms$forgetJoins(MinecraftServer server, CallbackInfo ci) {
		CountryRoadsJoinWait.clear();
	}
}
