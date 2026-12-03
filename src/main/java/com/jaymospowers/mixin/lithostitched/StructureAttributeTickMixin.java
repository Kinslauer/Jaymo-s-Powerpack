package com.jaymospowers.mixin.lithostitched;

import com.jaymospowers.core.Loaded;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Lithostitched checks every 5 ticks, on the server thread, which structure each player stands in (for structure
 * attributes such as music and fog) with StructureManager.getStructureWithPieceAt. That call gets the player's chunk and
 * every chunk holding a start it references with getChunk, which loads or makes them on the server thread; while the
 * world-gen workers were busy that waited past the 60 s watchdog and crashed the Deck server (2026-12-02 22:42). This
 * answers the check from chunks already made and loaded; a structure whose start chunk isn't loaded reads as none until
 * it is. Without Lithostitched (the dev game) this applies to nothing.
 */
@Pseudo
@Mixin(targets = "dev.worldgen.lithostitched.impl.worldgen.structure.StructureAttributeHandler", remap = false)
abstract class StructureAttributeTickMixin {
	@WrapOperation(method = "tick(Lnet/minecraft/server/level/ServerLevel;)V",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/StructureManager;getStructureWithPieceAt(Lnet/minecraft/core/BlockPos;Ljava/util/function/Predicate;)Lnet/minecraft/world/level/levelgen/structure/StructureStart;"),
			require = 0)
	private static StructureStart jaymospowers$loadedOnly(StructureManager manager, BlockPos pos, Predicate<Holder<Structure>> which,
			Operation<StructureStart> original, ServerLevel level) {
		return Loaded.structureWithPieceAt(level, pos, which);
	}
}
