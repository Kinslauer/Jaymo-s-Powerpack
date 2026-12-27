package com.jaymospowers.mixin;

import com.jaymospowers.core.Loaded;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.advancements.predicates.LocationPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Every second the game asks which structure each player stands in, for the advancements that hang on it. The answer lies
 * in the chunk the structure starts in, up to 8 chunks off, and where that isn't loaded yet the whole server waited for
 * it: 12% of its time and one 3.2 s tick on a test flight over saved land. Until it is loaded, a place now counts as
 * outside the structure; the next look a second later settles it.
 */
@Mixin(LocationPredicate.class)
abstract class WhereYouStandMixin {
	@WrapOperation(method = "matches", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/level/StructureManager;getStructureWithPieceAt(Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/HolderSet;)Lnet/minecraft/world/level/levelgen/structure/StructureStart;"))
	private StructureStart jaymospowers$whenLoaded(StructureManager structures, BlockPos pos, HolderSet<Structure> which, Operation<StructureStart> original,
		@Local(argsOnly = true) ServerLevel level) {
		return Loaded.structureStarts(level, pos) ? original.call(structures, pos, which) : StructureStart.INVALID_START;
	}
}
