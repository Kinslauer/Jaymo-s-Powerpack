package com.jaymoskingdoms.mixin.countryroads;

import com.jaymoskingdoms.RoadPool;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Country Roads only plans ({@link RoadPool#PLAN_ONLY}): it doesn't paint its roads into chunks as they load either. With
 * "roads in old chunks" on (our config), {@code Retrofit.onLoad} paints every loaded chunk that has no roads recorded, which
 * every plan-only chunk is, so it would only move the painting from generation to the first reload. Chunks it already
 * painted keep their roads ({@code RoadColumns}); the rest are the realms' to build (Roads).
 */
@Mixin(targets = "io.github.profetgit.countryroads.retro.Retrofit", remap = false)
abstract class RetrofitPlanOnlyMixin {
	@Inject(method = "onLoad", at = @At("HEAD"), cancellable = true, require = 0)
	private static void jaymoskingdoms$noRetrofit(ServerLevel level, LevelChunk chunk, boolean generated, CallbackInfo ci) {
		if (RoadPool.PLAN_ONLY) {
			ci.cancel();
		}
	}
}
