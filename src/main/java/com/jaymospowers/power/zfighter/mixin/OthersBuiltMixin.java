package com.jaymospowers.power.zfighter.mixin;

import com.jaymospowers.power.zfighter.others.Others;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.status.ChunkStatusTasks;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Nobody ever came to the Hush ({@link Others#HUSH}), so nothing was ever built there: no structure of any mod's is begun. */
@Mixin(ChunkStatusTasks.class)
abstract class OthersBuiltMixin {
	@WrapOperation(method = "generateStructureStarts", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/ChunkGenerator;createStructures(Lnet/minecraft/core/RegistryAccess;Lnet/minecraft/world/level/chunk/ChunkGeneratorStructureState;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/world/level/levelgen/structure/templatesystem/StructureTemplateManager;Lnet/minecraft/resources/ResourceKey;)V"))
	private static void jaymospowers$nobodyBuilt(ChunkGenerator generator, RegistryAccess registries, ChunkGeneratorStructureState state, StructureManager structures,
		ChunkAccess chunk, StructureTemplateManager templates, ResourceKey<Level> level, Operation<Void> original) {
		if (level != Others.HUSH) {
			original.call(generator, registries, state, structures, chunk, templates, level);
		}
	}
}
