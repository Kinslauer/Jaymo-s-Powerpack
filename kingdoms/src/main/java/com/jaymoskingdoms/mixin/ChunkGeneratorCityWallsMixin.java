package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.CityWalls;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.function.Predicate;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * As the world lays a seat compound or an Epic town out, a city wall goes round it ({@link CityWalls#wall}). Only here,
 * where world generation itself starts structures: a town laid out at run time (a kingdom crowned in one) isn't walled.
 */
@Mixin(ChunkGenerator.class)
abstract class ChunkGeneratorCityWallsMixin {
	@WrapOperation(method = "tryGenerateStructure", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/structure/Structure;generate(Lnet/minecraft/core/Holder;Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/core/RegistryAccess;Lnet/minecraft/world/level/chunk/ChunkGenerator;Lnet/minecraft/world/level/biome/BiomeSource;Lnet/minecraft/world/level/biome/Climate$Sampler;Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/levelgen/structure/templatesystem/StructureTemplateManager;JLnet/minecraft/world/level/ChunkPos;ILnet/minecraft/world/level/LevelHeightAccessor;Ljava/util/function/Predicate;)Lnet/minecraft/world/level/levelgen/structure/StructureStart;"))
	private StructureStart jaymoskingdoms$cityWalls(Structure structure, Holder<Structure> holder, ResourceKey<Level> dimension, RegistryAccess registries,
		ChunkGenerator generator, BiomeSource biomes, Climate.Sampler sampler, RandomState randomState, StructureTemplateManager templates, long seed,
		ChunkPos chunk, int references, LevelHeightAccessor heights, Predicate<Holder<Biome>> biomeOk, Operation<StructureStart> original) {
		StructureStart start = original.call(structure, holder, dimension, registries, generator, biomes, sampler, randomState, templates, seed, chunk,
			references, heights, biomeOk);
		return CityWalls.wall(start, holder, generator, biomes, randomState, seed, chunk, heights);
	}
}
