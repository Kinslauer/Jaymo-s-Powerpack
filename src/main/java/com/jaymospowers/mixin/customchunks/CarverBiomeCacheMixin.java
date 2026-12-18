package com.jaymospowers.mixin.customchunks;

import com.jaymospowers.core.CarverBiomes;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * New land's caves and canyons: for each new chunk, {@code generateCarvers} asks the biome of every chunk within 8 round
 * it (289 lookups). Vanilla keeps each chunk's answer on that chunk ({@code ChunkAccess.carverBiome}), so it's worked
 * out once, but only when it's given the world-gen region. One Dimension's stacked generator
 * ({@code codx.customchunks.gen.StackedChunkGenerator.buildTerrain}) builds each layer with no region, so vanilla takes
 * its other branch and samples the climate afresh for all 289, every chunk: 76 CPU seconds of a 2,209-chunk pregen on
 * the Deck (spark, 2026-12-18). Andy's world-gen pick: find it and fix it if safe. That branch's answer now comes from
 * {@link CarverBiomes}, which keeps it per generator, random state and chunk. The answer is the same pure function of
 * those as before, so nothing in the world changes.
 */
@Mixin(NoiseBasedChunkGenerator.class)
abstract class CarverBiomeCacheMixin {
	@WrapOperation(method = "generateCarvers", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/level/levelgen/NoiseBasedChunkGenerator;getBiomeGenerationSettingsForCarver(Lnet/minecraft/world/level/biome/BiomeResolver;Lnet/minecraft/world/level/ChunkPos;)Lnet/minecraft/world/level/biome/BiomeGenerationSettings;"))
	private BiomeGenerationSettings jaymospowers$keptCarverBiome(NoiseBasedChunkGenerator generator, BiomeResolver resolver,
			ChunkPos pos, Operation<BiomeGenerationSettings> original, @Local(argsOnly = true) RandomState randomState) {
		return CarverBiomes.get(generator, randomState, pos, () -> original.call(generator, resolver, pos));
	}
}
