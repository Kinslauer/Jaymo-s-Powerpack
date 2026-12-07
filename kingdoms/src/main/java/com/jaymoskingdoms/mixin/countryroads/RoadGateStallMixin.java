package com.jaymoskingdoms.mixin.countryroads;

import com.jaymoskingdoms.CountryRoadsStall;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A chunk worker Country Roads holds for its roads goes as soon as the server thread is two seconds late, whatever it is
 * waiting on ({@link CountryRoadsStall}), not only when Country Roads heard of a chunk wait in a world with roads: held,
 * no worker was left to make the chunk the server thread waited for, and the watchdog stopped the server. The chunk let go
 * is made without its wayside camp, as Country Roads already does when it lets one go.
 */
@Mixin(targets = "io.github.profetgit.countryroads.plan.RoadGate", remap = false)
abstract class RoadGateStallMixin {
	@WrapOperation(method = "awaitOrRelease", at = @At(value = "INVOKE",
		target = "Lio/github/profetgit/countryroads/plan/RoadGate;released(III)Z"), require = 0)
	private static boolean jaymoskingdoms$releasedOnStall(int chunkX, int chunkZ, int reach, Operation<Boolean> original) {
		return original.call(chunkX, chunkZ, reach) || CountryRoadsStall.heldUp();
	}

	@Inject(method = "serverStarting", at = @At("HEAD"), require = 0)
	private static void jaymoskingdoms$stallServer(MinecraftServer server, CallbackInfo ci) {
		CountryRoadsStall.server(server);
	}

	@Inject(method = "serverStopping", at = @At("HEAD"), require = 0)
	private static void jaymoskingdoms$stallServerGone(CallbackInfo ci) {
		CountryRoadsStall.server(null);
	}
}
