package com.jaymoskingdoms.mixin.countryroads;

import io.github.profetgit.countryroads.plan.ChunkMask;
import io.github.profetgit.countryroads.plan.RoadGate;
import io.github.profetgit.countryroads.plan.RoadNetwork;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * As a chunk's features begin, Country Roads reads the road masks of it and its eight neighbours, and for a chunk it
 * hasn't put off it read them outright: where the roads near one weren't planned yet the chunk worker planned them there
 * and then, and couldn't be let go while the server waited on it (Deck crash, 2026-12-02). Here it waits the way Country
 * Roads waits for its camps, asking without being held up (RoadNetworkReadyMixin) and letting go once the server has waited
 * on chunks too long; let go, it takes what is planned so far, as for a chunk put off.
 */
@Mixin(targets = "io.github.profetgit.countryroads.gen.GenContext", remap = false)
abstract class GenContextMaskMixin {
	/** The reach (blocks) Country Roads asks about before it reads a mask of what is planned so far ({@code maskNow}). */
	@Unique
	private static final int MASK_REACH = 180;

	@Redirect(method = "begin", at = @At(value = "INVOKE",
		target = "Lio/github/profetgit/countryroads/plan/RoadNetwork;mask(II)Lio/github/profetgit/countryroads/plan/ChunkMask;"), require = 0)
	private static ChunkMask jaymoskingdoms$maskOrLetGo(RoadNetwork network, int chunkX, int chunkZ) {
		if (RoadGate.awaitOrRelease(() -> network.plansReady(chunkX, chunkZ, MASK_REACH), new ChunkPos(chunkX, chunkZ))) {
			return network.mask(chunkX, chunkZ);
		}
		return network.maskNow(chunkX, chunkZ);
	}
}
