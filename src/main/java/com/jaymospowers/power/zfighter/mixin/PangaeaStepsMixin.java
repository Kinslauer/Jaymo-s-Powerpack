package com.jaymospowers.power.zfighter.mixin;

import com.jaymospowers.power.zfighter.pangaea.Pangaea;
import com.jaymospowers.power.zfighter.pangaea.PangaeaLand;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.status.ChunkStatusTasks;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Once the lands have joined, a chunk of the Overworld that wasn't kept is made as the joined land is ({@link PangaeaLand}), at the
 * same steps the game makes any chunk by; everything else goes on as it was.
 */
@Mixin(ChunkStatusTasks.class)
abstract class PangaeaStepsMixin {
	@WrapOperation(method = "generateStructureStarts", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/ChunkGenerator;createStructures(Lnet/minecraft/core/RegistryAccess;Lnet/minecraft/world/level/chunk/ChunkGeneratorStructureState;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/world/level/levelgen/structure/templatesystem/StructureTemplateManager;Lnet/minecraft/resources/ResourceKey;)V"))
	private static void jaymospowers$nothingBuilt(ChunkGenerator generator, RegistryAccess registries, ChunkGeneratorStructureState state, StructureManager structures,
		ChunkAccess chunk, StructureTemplateManager templates, ResourceKey<Level> level, Operation<Void> original) {
		if (Pangaea.joined(level, chunk.getPos()) == null) {
			original.call(generator, registries, state, structures, chunk, templates, level);
		}
	}

	@WrapOperation(method = "buildTerrain", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/ChunkGenerator;buildTerrain(Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/world/level/levelgen/blending/Blender;Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/level/biome/BiomeManager;Lnet/minecraft/server/level/WorldGenRegion;Ljava/util/Set;)Ljava/util/concurrent/CompletableFuture;"))
	private static CompletableFuture<ChunkAccess> jaymospowers$joinedGround(ChunkGenerator generator, ChunkAccess chunk, Blender blender, RandomState state,
		StructureManager structures, BiomeManager biomes, WorldGenRegion region, Set<Holder<Biome>> possible, Operation<CompletableFuture<ChunkAccess>> original) {
		PangaeaLand land = Pangaea.joined(region.getLevel().dimension(), chunk.getPos());
		return land == null ? original.call(generator, chunk, blender, state, structures, biomes, region, possible) : land.fill(chunk);
	}

	@WrapOperation(method = "generateFeatures", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/ChunkGenerator;applyBiomeDecoration(Lnet/minecraft/world/level/WorldGenLevel;Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/world/level/StructureManager;)V"))
	private static void jaymospowers$joinedDress(ChunkGenerator generator, WorldGenLevel level, ChunkAccess chunk, StructureManager structures, Operation<Void> original) {
		PangaeaLand land = Pangaea.joined(level.getLevel().dimension(), chunk.getPos());
		if (land == null) {
			original.call(generator, level, chunk, structures);
		} else {
			land.dress(level, chunk, structures);
		}
	}
}
