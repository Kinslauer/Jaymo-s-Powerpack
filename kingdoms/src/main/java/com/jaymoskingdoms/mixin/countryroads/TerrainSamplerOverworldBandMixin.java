package com.jaymoskingdoms.mixin.countryroads;

import com.jaymoskingdoms.Stacked;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Country Roads plans its roads over the ground its terrain sampler reads from the level's generator. A stacked level's
 * generator answers with the top band that has ground (the Cloud Sea's overcast), so in a One Dimension world roads would
 * be graded to the clouds. Here the sampler reads the Overworld band's generator in the band's own heights
 * ({@link Stacked#overworldBand}), as in an ordinary world. Nothing changes in an ordinary world.
 */
@Mixin(targets = "io.github.profetgit.countryroads.world.TerrainSampler", remap = false)
abstract class TerrainSamplerOverworldBandMixin {
	@Shadow @Final @Mutable
	private LevelHeightAccessor level;

	@Redirect(method = "<init>(Lnet/minecraft/server/level/ServerLevel;)V", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/server/level/ServerChunkCache;getGenerator()Lnet/minecraft/world/level/chunk/ChunkGenerator;"), require = 0)
	private static ChunkGenerator jaymoskingdoms$bandGenerator(ServerChunkCache cache) {
		Stacked.Ground band = cache.getLevel() instanceof ServerLevel level ? Stacked.overworldBand(level) : null;
		return band != null ? band.generator() : cache.getGenerator();
	}

	@Redirect(method = "<init>(Lnet/minecraft/server/level/ServerLevel;)V", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/server/level/ServerChunkCache;randomState()Lnet/minecraft/world/level/levelgen/RandomState;"), require = 0)
	private static RandomState jaymoskingdoms$bandRandom(ServerChunkCache cache) {
		Stacked.Ground band = cache.getLevel() instanceof ServerLevel level ? Stacked.overworldBand(level) : null;
		return band != null ? band.randomState() : cache.randomState();
	}

	/** The band's own heights (the stacked level's run from the bottom of the Nether band to the top of the Aether's). */
	@Inject(method = "<init>(Lnet/minecraft/server/level/ServerLevel;)V", at = @At("TAIL"), require = 0)
	private void jaymoskingdoms$bandHeights(ServerLevel serverLevel, CallbackInfo ci) {
		Stacked.Ground band = Stacked.overworldBand(serverLevel);
		if (band != null) {
			this.level = LevelHeightAccessor.create(band.heights().getMinY(), band.heights().getHeight());
		}
	}
}
