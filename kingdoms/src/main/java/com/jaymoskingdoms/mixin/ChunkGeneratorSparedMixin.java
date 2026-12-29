package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.spared.SparedLine;
import com.jaymoskingdoms.spared.SparedSites;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.function.Predicate;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The Spared's own places are begun there and nowhere else, whatever its country, with nothing else built on top of them ({@link
 * SparedSites#kept}); and the Fall Line comes down on each chunk of it once all that would have been there is ({@link SparedLine#lay}).
 */
@Mixin(ChunkGenerator.class)
abstract class ChunkGeneratorSparedMixin {
	@WrapOperation(method = "tryGenerateStructure", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/structure/Structure;generate(Lnet/minecraft/core/Holder;Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/core/RegistryAccess;Lnet/minecraft/world/level/chunk/ChunkGenerator;Lnet/minecraft/world/level/biome/BiomeSource;Lnet/minecraft/world/level/biome/Climate$Sampler;Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/levelgen/structure/templatesystem/StructureTemplateManager;JLnet/minecraft/world/level/ChunkPos;ILnet/minecraft/world/level/LevelHeightAccessor;Ljava/util/function/Predicate;)Lnet/minecraft/world/level/levelgen/structure/StructureStart;"))
	private StructureStart jaymoskingdoms$sparedPlaces(Structure structure, Holder<Structure> holder, ResourceKey<Level> dimension, RegistryAccess registries,
		ChunkGenerator generator, BiomeSource biomes, Climate.Sampler sampler, RandomState randomState, StructureTemplateManager templates, long seed,
		ChunkPos chunk, int references, LevelHeightAccessor heights, Predicate<Holder<Biome>> biomeOk, Operation<StructureStart> original) {
		if (!SparedSites.kept(structure, dimension, chunk)) {
			return StructureStart.INVALID_START;
		}
		return original.call(structure, holder, dimension, registries, generator, biomes, sampler, randomState, templates, seed, chunk, references, heights,
			structure instanceof SparedSites.Site ? (Predicate<Holder<Biome>>) biome -> true : biomeOk);
	}

	@Inject(method = "applyBiomeDecoration", at = @At("RETURN"))
	private void jaymoskingdoms$fallLine(WorldGenLevel level, ChunkAccess chunk, StructureManager structures, CallbackInfo ci) {
		if (SparedLine.its(level)) {
			SparedLine.lay(level, (ChunkGenerator) (Object) this, chunk);
		}
	}
}
