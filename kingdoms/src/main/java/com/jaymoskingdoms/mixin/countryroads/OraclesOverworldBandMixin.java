package com.jaymoskingdoms.mixin.countryroads;

import com.jaymoskingdoms.Stacked;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.RandomState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Country Roads in One Dimension worlds (Andy, 2026-12-01: "clear the one dimension bug since we already know of it").
 * Country Roads finds the villages its roads join, the structures they keep clear of and its wayside camps through the
 * level's own generator, structure state and random state. In a stacked world those are the whole stack's: its structure
 * state places nothing, so Country Roads saw no village at all ("sets=[] found=0") and laid no road anywhere, the same
 * blind spot Moog's Paths had (mixin/moogspaths). Here they read the Overworld band's own ({@link Stacked#overworldBand}),
 * as an ordinary world gives them; the band keeps the Overworld's heights. Nothing changes in an ordinary world.
 */
@Mixin(targets = {
	"io.github.profetgit.countryroads.world.VillageOracle",
	"io.github.profetgit.countryroads.world.StructureOracle",
	"io.github.profetgit.countryroads.plan.Camps"
}, remap = false)
abstract class OraclesOverworldBandMixin {
	@Redirect(method = {"<init>", "*"}, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/server/level/ServerChunkCache;getGenerator()Lnet/minecraft/world/level/chunk/ChunkGenerator;"), require = 0)
	private ChunkGenerator jaymoskingdoms$bandGenerator(ServerChunkCache cache) {
		Stacked.Ground band = cache.getLevel() instanceof ServerLevel level ? Stacked.overworldBand(level) : null;
		return band != null ? band.generator() : cache.getGenerator();
	}

	@Redirect(method = {"<init>", "*"}, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/server/level/ServerChunkCache;getGeneratorState()Lnet/minecraft/world/level/chunk/ChunkGeneratorStructureState;"), require = 0)
	private ChunkGeneratorStructureState jaymoskingdoms$bandStructures(ServerChunkCache cache) {
		Stacked.Ground band = cache.getLevel() instanceof ServerLevel level ? Stacked.overworldBand(level) : null;
		return band != null ? band.structures() : cache.getGeneratorState();
	}

	@Redirect(method = {"<init>", "*"}, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/server/level/ServerChunkCache;randomState()Lnet/minecraft/world/level/levelgen/RandomState;"), require = 0)
	private RandomState jaymoskingdoms$bandRandom(ServerChunkCache cache) {
		Stacked.Ground band = cache.getLevel() instanceof ServerLevel level ? Stacked.overworldBand(level) : null;
		return band != null ? band.randomState() : cache.randomState();
	}
}
