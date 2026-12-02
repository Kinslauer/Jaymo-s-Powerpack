package com.jaymoskingdoms.mixin.moogspaths;

import com.jaymoskingdoms.Stacked;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.RandomState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Roads out of towns didn't generate in One Dimension worlds (Andy, 2026-12-01: "roads dont seem to generate anymore").
 * Moog's Paths finds the towns its roads start from (villages, our realms' ATi compounds, Grim Kingdoms keeps, MVS houses)
 * and plans their ground through the level's own generator, structure state and random state. In a stacked world those
 * are the whole stack's: its structure state places nothing, and its generator answers with the top band that has ground
 * (the Cloud Sea's overcast), whose biomes hold no town. So every spot came back "no structure generates here" and no road
 * was ever started. Here Moog's Paths reads the Overworld band's own generator, structure state and random state instead
 * ({@link Stacked#overworldBand}), as an ordinary world would give it; the band keeps the Overworld's own heights. Nothing
 * changes in an ordinary world or without Moog's Paths.
 */
@Pseudo
@Mixin(targets = {
	"com.finndog.moogs_paths.world.StructureAnchors",
	"com.finndog.moogs_paths.world.deferred.PathfindWorker",
	"com.finndog.moogs_paths.world.deferred.LiveChunkPlacer",
	"com.finndog.moogs_paths.api.MoogsPathsLocator"
}, remap = false)
abstract class PathsOverworldBandMixin {
	@Redirect(method = "*", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/server/level/ServerChunkCache;getGenerator()Lnet/minecraft/world/level/chunk/ChunkGenerator;"), require = 0)
	private static ChunkGenerator jaymoskingdoms$bandGenerator(ServerChunkCache cache) {
		Stacked.Ground band = cache.getLevel() instanceof ServerLevel level ? Stacked.overworldBand(level) : null;
		return band != null ? band.generator() : cache.getGenerator();
	}

	@Redirect(method = "*", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/server/level/ServerChunkCache;getGeneratorState()Lnet/minecraft/world/level/chunk/ChunkGeneratorStructureState;"), require = 0)
	private static ChunkGeneratorStructureState jaymoskingdoms$bandStructures(ServerChunkCache cache) {
		Stacked.Ground band = cache.getLevel() instanceof ServerLevel level ? Stacked.overworldBand(level) : null;
		return band != null ? band.structures() : cache.getGeneratorState();
	}

	@Redirect(method = "*", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/server/level/ServerChunkCache;randomState()Lnet/minecraft/world/level/levelgen/RandomState;"), require = 0)
	private static RandomState jaymoskingdoms$bandRandom(ServerChunkCache cache) {
		Stacked.Ground band = cache.getLevel() instanceof ServerLevel level ? Stacked.overworldBand(level) : null;
		return band != null ? band.randomState() : cache.randomState();
	}
}
