package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.RegionalStyles;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.List;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Draws a shared pool's structure with the weights of the continent it's on ({@link RegionalStyles#weighted}), at the
 * chunks the pool may start one in.
 */
@Mixin(ChunkGenerator.class)
abstract class ChunkGeneratorRegionalStylesMixin {
	@WrapOperation(method = "lambda$createStructures$0", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/level/levelgen/structure/StructureSet;structures()Ljava/util/List;"))
	private List<StructureSet.StructureSelectionEntry> jaymoskingdoms$regionalStyles(StructureSet set,
		Operation<List<StructureSet.StructureSelectionEntry>> original,
		@Local(argsOnly = true) ChunkGeneratorStructureState state,
		@Local(argsOnly = true) ChunkPos chunk,
		@Local(argsOnly = true) ResourceKey<Level> level) {
		List<StructureSet.StructureSelectionEntry> entries = original.call(set);
		if (entries.size() <= 1 || !set.placement().isStructureChunk(state, chunk.x(), chunk.z())) {
			return entries;
		}
		return RegionalStyles.weighted(state, chunk, level, entries);
	}
}
