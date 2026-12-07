package com.jaymoskingdoms.mixin.countryroads;

import com.jaymoskingdoms.CountryRoadsJoinWait;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * While a joining player waits on the chunks round their spawn, Country Roads hears that the server is waiting on them
 * ({@link CountryRoadsJoinWait}), so it lets them go after its two seconds instead of holding them until every road
 * round the spawn is planned (8 minutes of "Preparing spawn area 16%" on a new world on the Deck).
 */
@Mixin(targets = "net.minecraft.server.network.config.PrepareSpawnTask$Preparing")
abstract class PrepareSpawnRoadWaitMixin {
	@Shadow
	@Final
	private ServerLevel spawnLevel;
	@Shadow
	@Final
	private CompletableFuture<Vec3> spawnPosition;
	@Shadow
	private @Nullable CompletableFuture<?> chunkLoadFuture;

	@Inject(method = "tick", at = @At("RETURN"))
	private void jaymoskingdoms$roadsHearTheWait(CallbackInfoReturnable<?> cir) {
		CompletableFuture<?> loading = this.chunkLoadFuture;
		Vec3 spawn = this.spawnPosition.getNow(null);
		if (loading != null && !loading.isDone() && spawn != null) {
			CountryRoadsJoinWait.waiting(this, this.spawnLevel, ChunkPos.containing(BlockPos.containing(spawn)));
		} else {
			CountryRoadsJoinWait.done(this);
		}
	}

	@Inject(method = "cancel", at = @At("HEAD"))
	private void jaymoskingdoms$roadsStopWaiting(CallbackInfo ci) {
		CountryRoadsJoinWait.done(this);
	}
}
