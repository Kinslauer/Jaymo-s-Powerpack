package com.jaymoskingdoms.mixin.countryroads;

import com.jaymoskingdoms.Stacked;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Country Roads answers its own ground questions from its terrain cache only when the generator asked is the level's own.
 * With its village finding moved to the Overworld band (OraclesOverworldBandMixin) the generator asked is the band's, so
 * the level's is read as the band's here too, or a stacked world would fall back to the slow path for every column.
 */
@Mixin(targets = "io.github.profetgit.countryroads.world.FastHeights", remap = false)
abstract class FastHeightsOverworldBandMixin {
	@Redirect(method = "height", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/server/level/ServerChunkCache;getGenerator()Lnet/minecraft/world/level/chunk/ChunkGenerator;"), require = 0)
	private static ChunkGenerator jaymoskingdoms$bandGenerator(ServerChunkCache cache) {
		Stacked.Ground band = cache.getLevel() instanceof ServerLevel level ? Stacked.overworldBand(level) : null;
		return band != null ? band.generator() : cache.getGenerator();
	}

	@Redirect(method = "height", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/server/level/ServerChunkCache;randomState()Lnet/minecraft/world/level/levelgen/RandomState;"), require = 0)
	private static RandomState jaymoskingdoms$bandRandom(ServerChunkCache cache) {
		Stacked.Ground band = cache.getLevel() instanceof ServerLevel level ? Stacked.overworldBand(level) : null;
		return band != null ? band.randomState() : cache.randomState();
	}
}
