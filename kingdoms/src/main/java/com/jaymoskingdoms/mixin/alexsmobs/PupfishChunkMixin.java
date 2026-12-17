package com.jaymoskingdoms.mixin.alexsmobs;

import com.jaymoskingdoms.wild.DevilsPalm;
import com.jaymoskingdoms.wild.PupfishHole;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Alex's Mobs' search for the pupfish's one chunk, in a One Dimension world: run on the Overworld band's own generator
 * ({@link PupfishHole#attempt}), since Alex's Mobs only looks with a plain noise generator and a stacked level has none.
 * A stacked world that already gave up searches once more each start until it finds one. Both only where there's no
 * Devil's Hole: where there is one, its pool is the pupfish's chunk ({@link #jaymoskingdoms$devilsHole}).
 * Skipped without Alex's Mobs.
 */
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.world.AMWorldData", remap = false)
abstract class PupfishChunkMixin {
	@Shadow private ServerLevel level;
	@Shadow private ChunkPos pupfishChunk;
	@Shadow private int pupfishSeedAddition;
	@Shadow private long startPupfishSearchTimestamp;
	@Shadow private boolean noPupfishChunk;

	@Unique private boolean jaymoskingdoms$retried;

	/**
	 * The pupfish live only in the Devil's Hole (Andy's pick f1): once its place is known ({@link DevilsPalm#pool}), that
	 * pool's chunk is the pupfish's, whatever Alex's Mobs picked or gave up on. While it's being worked out (a few seconds,
	 * off the main thread, the first time), Alex's own search waits rather than pick a chunk of its own. A world with no
	 * desert near enough for one falls back to Alex's search (in a stacked world, ours below).
	 */
	@Inject(method = "tickPupfish", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymoskingdoms$devilsHole(CallbackInfo ci) {
		if (this.level == null) {
			return;
		}
		DevilsPalm.Pool pool = DevilsPalm.pool(this.level);
		if (pool != null) {
			ChunkPos chunk = ChunkPos.containing(pool.middle());
			if (!chunk.equals(this.pupfishChunk) || this.noPupfishChunk) {
				this.pupfishChunk = chunk;
				this.noPupfishChunk = false;
				((SavedData) (Object) this).setDirty();
			}
			ci.cancel();
		} else if (!DevilsPalm.poolKnown(this.level)) {
			ci.cancel();
		}
	}

	@Inject(method = "tickPupfish", at = @At("HEAD"), require = 0)
	private void jaymoskingdoms$retryStacked(CallbackInfo ci) {
		if (this.jaymoskingdoms$retried) {
			return;
		}
		this.jaymoskingdoms$retried = true;
		if (this.noPupfishChunk && this.pupfishChunk == null && PupfishHole.stacked(this.level)) {
			// gave up only because the search could never look here: look again, the right way
			this.noPupfishChunk = false;
			this.startPupfishSearchTimestamp = -1L;
			this.pupfishSeedAddition = 0;
		}
	}

	@Inject(method = "searchForPupfishChunk", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymoskingdoms$searchBand(CallbackInfo ci) {
		if (!PupfishHole.stacked(this.level)) {
			return;
		}
		ci.cancel();
		ChunkPos found = PupfishHole.attempt(this.level, this.pupfishSeedAddition);
		this.pupfishSeedAddition++;
		if (found != null) {
			this.pupfishChunk = found;
			((SavedData) (Object) this).setDirty();
		}
	}
}
