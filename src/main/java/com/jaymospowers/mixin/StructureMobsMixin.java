package com.jaymospowers.mixin;

import com.jaymospowers.core.Loaded;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A structure with mobs of its own (a fortress, an outpost) is looked up for every mob about to spawn in it, in the chunk
 * it starts in. Where that chunk isn't loaded yet the server waited for it; now the land's own mobs spawn until it is.
 */
@Mixin(ChunkGenerator.class)
abstract class StructureMobsMixin {
	@WrapOperation(method = "getMobsAt", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/level/StructureManager;fillStartsForStructure(Lnet/minecraft/world/level/levelgen/structure/Structure;Lit/unimi/dsi/fastutil/longs/LongSet;Ljava/util/function/Consumer;)V"))
	private void jaymospowers$whenLoaded(StructureManager structures, Structure structure, LongSet starts, Consumer<StructureStart> found, Operation<Void> original,
		@Local(argsOnly = true) Level level, @Local(argsOnly = true) BlockPos pos) {
		if (!(level instanceof ServerLevel server) || Loaded.structureStarts(server, pos)) {
			original.call(structures, structure, starts, found);
		}
	}
}
