package com.jaymoskingdoms.mixin.countryroads;

import com.jaymoskingdoms.RoadPool;
import java.util.concurrent.CompletableFuture;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Country Roads only plans ({@link RoadPool#PLAN_ONLY}), so nothing it gates a chunk for is ever laid:
 * <ul>
 * <li>a chunk's first load isn't held for its wayside camp ({@code camp}, which {@code ChunkLoadGateMixin} asks without
 * {@code GenContext.skipRoads}): the wait planned the region's roads first, on the chunk's way in;</li>
 * <li>a chunk the server waits on doesn't push the roads round it to the front of the planning queue ({@code urgent}):
 * nothing there will be painted, so that planning is only work.</li>
 * </ul>
 */
@Mixin(targets = "io.github.profetgit.countryroads.plan.RoadGate", remap = false)
abstract class RoadGatePlanOnlyMixin {
	@Inject(method = "camp", at = @At("HEAD"), cancellable = true, require = 0)
	private static void jaymoskingdoms$noCampGate(ServerLevel level, ChunkPos pos, long rank, CallbackInfoReturnable<CompletableFuture<Void>> cir) {
		if (RoadPool.PLAN_ONLY) {
			cir.setReturnValue(null);
		}
	}

	@Inject(method = "urgent", at = @At("HEAD"), cancellable = true, require = 0)
	private static void jaymoskingdoms$notUrgent(ServerLevel level, int chunkX, int chunkZ, CallbackInfo ci) {
		if (RoadPool.PLAN_ONLY) {
			ci.cancel();
		}
	}
}
