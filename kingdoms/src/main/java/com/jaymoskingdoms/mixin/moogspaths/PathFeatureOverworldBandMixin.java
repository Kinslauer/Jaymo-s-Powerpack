package com.jaymoskingdoms.mixin.moogspaths;

import com.jaymoskingdoms.Stacked;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * The chunk-by-chunk half of {@link PathsOverworldBandMixin}: Moog's Paths' feature lays a road's blocks in a chunk at
 * heights it reads from the generator it is handed and the level's random state. In a stacked world both are made the
 * Overworld band's, so the road it lays agrees with the route it planned there.
 */
@Pseudo
@Mixin(targets = "com.finndog.moogs_paths.world.PathChunkFeature", remap = false)
abstract class PathFeatureOverworldBandMixin {
	@ModifyVariable(method = "placeInChunk", at = @At("HEAD"), argsOnly = true, require = 0)
	private ChunkGenerator jaymoskingdoms$bandGenerator(ChunkGenerator generator, WorldGenLevel level) {
		Stacked.Ground band = Stacked.overworldBand(level.getLevel());
		return band != null ? band.generator() : generator;
	}

	@Redirect(method = "placeInChunk", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/server/level/ServerChunkCache;randomState()Lnet/minecraft/world/level/levelgen/RandomState;"), require = 0)
	private RandomState jaymoskingdoms$bandRandom(ServerChunkCache cache) {
		Stacked.Ground band = cache.getLevel() instanceof ServerLevel level ? Stacked.overworldBand(level) : null;
		return band != null ? band.randomState() : cache.randomState();
	}
}
