package com.jaymoskingdoms.mixin.speed;

import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Every look at a chunk asks for it to be held loaded for a tick, by a ticket made, filed and thrown away again next
 * tick. A chunk near enough to somebody that its blocks tick is already held by more than that, so a look at one that is
 * made just gets it. At the edge, and for land not made, the game's own way stands.
 */
@Mixin(ServerChunkCache.class)
abstract class HeldChunksMixin {
	@Shadow
	@Nullable
	protected abstract ChunkHolder getVisibleChunkIfPresent(long key);

	@Shadow
	private boolean chunkAbsent(@Nullable ChunkHolder chunkHolder, int targetTicketLevel) {
		throw new AssertionError();
	}

	@Shadow
	private void storeInCache(long pos, @Nullable ChunkAccess chunk, ChunkStatus status) {
		throw new AssertionError();
	}

	@Inject(method = "getChunk", cancellable = true, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/server/level/ServerChunkCache;getChunkFutureMainThread(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Ljava/util/concurrent/CompletableFuture;"))
	private void jaymoskingdoms$alreadyHeld(int x, int z, ChunkStatus status, boolean make, CallbackInfoReturnable<ChunkAccess> cir) {
		if (status != ChunkStatus.FULL) {
			return;
		}
		long pos = ChunkPos.pack(x, z);
		ChunkHolder holder = this.getVisibleChunkIfPresent(pos);
		if (this.chunkAbsent(holder, ChunkLevel.byStatus(FullChunkStatus.BLOCK_TICKING))) {
			return;
		}
		ChunkAccess chunk = holder.getChunkIfPresent(ChunkStatus.FULL);
		if (chunk != null) {
			this.storeInCache(pos, chunk, status);
			cir.setReturnValue(chunk);
		}
	}
}
